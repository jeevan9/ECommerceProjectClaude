package com.ecommerce.orderservice.kafka;

import com.ecommerce.common.event.PaymentFailedEvent;
import com.ecommerce.common.event.PaymentSuccessEvent;
import com.ecommerce.orderservice.domain.Order;
import com.ecommerce.orderservice.repository.OrderRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.support.Acknowledgment;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * OrderEventConsumer — listens to payment-success and payment-failed topics.
 *
 * INTERVIEW TALKING POINT — Idempotent Consumer Design:
 *
 * PROBLEM: Kafka delivers at-least-once by default.
 * A message can be re-delivered if:
 * - Consumer crashes after processing but before committing offset
 * - Network partition causes rebalance mid-processing
 *
 * SOLUTION — IDEMPOTENT CONSUMER:
 * Strategy 1: Check-then-act (our approach)
 *   - Check if order is ALREADY in target status before updating
 *   - If already in correct status → skip (no-op)
 *   - Uses the ORDER's current status as the idempotency guard
 *
 * Strategy 2: Idempotency Key table
 *   - Store processed eventId in DB (PROCESSED_EVENTS table)
 *   - Before processing: check if eventId already exists
 *   - If exists: skip processing
 *   - More reliable for complex operations
 *
 * INTERVIEW TALKING POINT — Manual Acknowledgment (enable-auto-commit=false):
 * - Auto-commit: offset committed on schedule (may commit before processing completes)
 * - Manual: ack.acknowledge() only called AFTER successful processing
 * - Ensures: if consumer crashes mid-processing, Kafka re-delivers the message
 * - Combined with idempotent consumer: exactly-once semantics at application layer
 *
 * INTERVIEW TALKING POINT — Dead Letter Queue (DLQ):
 * - If processing fails repeatedly → message sent to order-created.DLQ topic
 * - DLQ allows manual inspection, replay, or alerting
 * - DLQ messages are retained longer (30 days) for forensic analysis
 * - Prevents "poison message" from blocking the consumer forever
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class OrderEventConsumer {

    private final OrderRepository orderRepository;

    @KafkaListener(
        topics = "payment-success",
        groupId = "order-service-group",
        containerFactory = "kafkaListenerContainerFactory"
    )
    @Transactional
    public void onPaymentSuccess(ConsumerRecord<String, PaymentSuccessEvent> record,
                                  Acknowledgment ack) {
        PaymentSuccessEvent event = record.value();
        log.info("Received PaymentSuccessEvent: orderId={} paymentId={} eventId={}",
                event.getOrderId(), event.getPaymentId(), event.getEventId());

        try {
            orderRepository.findById(event.getOrderId()).ifPresentOrElse(order -> {
                // IDEMPOTENCY CHECK: Skip if already in CONFIRMED status
                if (order.getStatus() == Order.OrderStatus.CONFIRMED) {
                    log.warn("Order {} already CONFIRMED — skipping duplicate event {}",
                            event.getOrderId(), event.getEventId());
                    return;
                }

                if (!order.canTransitionTo(Order.OrderStatus.CONFIRMED)) {
                    log.error("Invalid state transition: {} → CONFIRMED for orderId={}",
                            order.getStatus(), event.getOrderId());
                    return;
                }

                order.setPaymentId(event.getPaymentId());
                order.transitionTo(Order.OrderStatus.CONFIRMED,
                    "Payment successful: " + event.getTransactionId());
                orderRepository.save(order);

                log.info("Order {} confirmed after payment success", event.getOrderId());
            }, () -> log.error("Order {} not found for PaymentSuccessEvent", event.getOrderId()));

            ack.acknowledge(); // Commit offset only after successful processing

        } catch (Exception ex) {
            log.error("Error processing PaymentSuccessEvent for orderId={}: {}",
                    event.getOrderId(), ex.getMessage(), ex);
            // DO NOT ack — Kafka will redeliver. DLQ handles repeated failures.
            throw ex;
        }
    }

    @KafkaListener(
        topics = "payment-failed",
        groupId = "order-service-group",
        containerFactory = "kafkaListenerContainerFactory"
    )
    @Transactional
    public void onPaymentFailed(ConsumerRecord<String, PaymentFailedEvent> record,
                                 Acknowledgment ack) {
        PaymentFailedEvent event = record.value();
        log.info("Received PaymentFailedEvent: orderId={} reason={} eventId={}",
                event.getOrderId(), event.getFailureReason(), event.getEventId());

        try {
            orderRepository.findById(event.getOrderId()).ifPresentOrElse(order -> {
                // IDEMPOTENCY CHECK
                if (order.getStatus() == Order.OrderStatus.CANCELLED
                        || order.getStatus() == Order.OrderStatus.PAYMENT_FAILED) {
                    log.warn("Order {} already in terminal state {} — skipping",
                            event.getOrderId(), order.getStatus());
                    return;
                }

                order.transitionTo(Order.OrderStatus.PAYMENT_FAILED,
                    "Payment failed: " + event.getFailureCode() + " - " + event.getFailureReason());
                order.setCancellationReason(event.getFailureReason());
                orderRepository.save(order);

                log.info("Order {} marked PAYMENT_FAILED", event.getOrderId());
            }, () -> log.error("Order {} not found for PaymentFailedEvent", event.getOrderId()));

            ack.acknowledge();

        } catch (Exception ex) {
            log.error("Error processing PaymentFailedEvent for orderId={}: {}",
                    event.getOrderId(), ex.getMessage(), ex);
            throw ex;
        }
    }
}
