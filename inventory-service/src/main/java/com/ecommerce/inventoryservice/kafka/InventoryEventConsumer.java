package com.ecommerce.inventoryservice.kafka;

import com.ecommerce.common.event.InventoryReservedEvent;
import com.ecommerce.common.event.OrderCreatedEvent;
import com.ecommerce.common.event.PaymentFailedEvent;
import com.ecommerce.inventoryservice.domain.Inventory;
import com.ecommerce.inventoryservice.repository.InventoryRepository;
import com.ecommerce.inventoryservice.repository.StockReservationRepository;
import com.ecommerce.inventoryservice.domain.StockReservation;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.support.Acknowledgment;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * InventoryEventConsumer — reacts to OrderCreated and PaymentFailed events.
 *
 * INTERVIEW TALKING POINT — Bulkhead Pattern:
 * - Isolates failures between components (like ship bulkheads prevent flooding)
 * - Thread pool isolation: Inventory consumer has its own thread pool
 * - If payment-failed processing is slow, it doesn't starve order-created processing
 * - Resilience4j @Bulkhead limits concurrent calls to a downstream service
 * - Two types: SEMAPHORE (limits concurrent calls) and THREAD_POOL (dedicated threads)
 *
 * INTERVIEW TALKING POINT — Saga Compensating Transactions:
 * When PaymentFailed is received:
 * 1. Release reserved stock (inventory compensation)
 * 2. This implements the rollback of the "reserve stock" step in our Saga
 * 3. Choreography: PaymentService publishes PaymentFailed → InventoryService reacts
 * 4. No central coordinator needed
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class InventoryEventConsumer {

    private final InventoryRepository inventoryRepository;
    private final StockReservationRepository reservationRepository;
    private final KafkaTemplate<String, Object> kafkaTemplate;

    @KafkaListener(
        topics = "order-created",
        groupId = "inventory-service-group",
        containerFactory = "kafkaListenerContainerFactory"
    )
    @Transactional
    public void onOrderCreated(ConsumerRecord<String, OrderCreatedEvent> record, Acknowledgment ack) {
        OrderCreatedEvent event = record.value();
        log.info("Processing OrderCreatedEvent: orderId={} eventId={}",
                event.getOrderId(), event.getEventId());

        try {
            // IDEMPOTENCY: Check if we already processed this order
            if (reservationRepository.existsByOrderId(event.getOrderId())) {
                log.warn("Order {} already processed — idempotent skip", event.getOrderId());
                ack.acknowledge();
                return;
            }

            List<InventoryReservedEvent.ReservationDetail> reservations = new ArrayList<>();
            boolean allReserved = true;

            // Reserve stock for each item using PESSIMISTIC LOCK
            for (OrderCreatedEvent.OrderItem item : event.getItems()) {
                Long productId = Long.parseLong(item.getProductId());
                Inventory inventory = inventoryRepository.findByProductIdForUpdate(productId)
                        .orElse(null);

                if (inventory == null || !inventory.hasAvailableStock(item.getQuantity())) {
                    log.warn("Insufficient stock for productId={} orderId={}",
                            productId, event.getOrderId());
                    allReserved = false;
                    break;
                }

                inventory.reserve(item.getQuantity());
                inventoryRepository.save(inventory);

                String reservationId = UUID.randomUUID().toString();
                StockReservation reservation = StockReservation.builder()
                        .reservationId(reservationId)
                        .orderId(event.getOrderId())
                        .productId(productId)
                        .quantityReserved(item.getQuantity())
                        .status(StockReservation.ReservationStatus.RESERVED)
                        .reservedAt(Instant.now())
                        .build();
                reservationRepository.save(reservation);

                reservations.add(new InventoryReservedEvent.ReservationDetail(
                        item.getProductId(), item.getQuantity(), reservationId));
            }

            if (allReserved) {
                // Publish InventoryReserved → Payment Service will pick this up
                InventoryReservedEvent reservedEvent = InventoryReservedEvent.builder()
                        .eventId(UUID.randomUUID().toString())
                        .correlationId(event.getCorrelationId())
                        .occurredAt(Instant.now())
                        .sourceService("inventory-service")
                        .orderId(event.getOrderId())
                        .userId(event.getUserId())
                        .reservations(reservations)
                        .reservedAt(Instant.now())
                        .build();

                kafkaTemplate.send("inventory-reserved", event.getOrderId(), reservedEvent);
                log.info("Stock reserved and InventoryReservedEvent published for orderId={}",
                        event.getOrderId());
            } else {
                // Saga: compensation — release any already-reserved items
                // Publish inventory failed → order-service marks order as CANCELLED
                log.error("Stock reservation failed for orderId={}", event.getOrderId());
                kafkaTemplate.send("payment-failed", event.getOrderId(),
                    buildInventoryFailedAsPaymentFailed(event));
            }

            ack.acknowledge();

        } catch (Exception ex) {
            log.error("Error processing OrderCreatedEvent orderId={}: {}",
                    event.getOrderId(), ex.getMessage(), ex);
            throw ex; // trigger retry → DLQ
        }
    }

    @KafkaListener(
        topics = "payment-failed",
        groupId = "inventory-service-group"
    )
    @Transactional
    public void onPaymentFailed(ConsumerRecord<String, PaymentFailedEvent> record, Acknowledgment ack) {
        PaymentFailedEvent event = record.value();
        log.info("Releasing stock for failed payment: orderId={}", event.getOrderId());

        try {
            // Saga compensating transaction: release reserved stock
            List<StockReservation> reservations =
                reservationRepository.findByOrderIdAndStatus(
                    event.getOrderId(), StockReservation.ReservationStatus.RESERVED);

            for (StockReservation reservation : reservations) {
                inventoryRepository.findByProductIdForUpdate(reservation.getProductId())
                        .ifPresent(inventory -> {
                            inventory.release(reservation.getQuantityReserved());
                            inventoryRepository.save(inventory);
                            reservation.setStatus(StockReservation.ReservationStatus.RELEASED);
                            reservationRepository.save(reservation);
                        });
            }

            log.info("Stock released for orderId={} ({} items)", event.getOrderId(), reservations.size());
            ack.acknowledge();

        } catch (Exception ex) {
            log.error("Error releasing stock for orderId={}: {}",
                    event.getOrderId(), ex.getMessage(), ex);
            throw ex;
        }
    }

    private com.ecommerce.common.event.PaymentFailedEvent buildInventoryFailedAsPaymentFailed(
            OrderCreatedEvent event) {
        return com.ecommerce.common.event.PaymentFailedEvent.builder()
                .eventId(UUID.randomUUID().toString())
                .correlationId(event.getCorrelationId())
                .occurredAt(Instant.now())
                .sourceService("inventory-service")
                .orderId(event.getOrderId())
                .userId(event.getUserId())
                .failureReason("Insufficient stock for one or more items")
                .failureCode("INVENTORY_INSUFFICIENT")
                .failedAt(Instant.now())
                .retryable(false)
                .build();
    }
}
