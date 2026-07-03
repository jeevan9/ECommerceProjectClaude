package com.ecommerce.paymentservice.kafka;

import com.ecommerce.common.event.InventoryReservedEvent;
import com.ecommerce.common.event.PaymentFailedEvent;
import com.ecommerce.common.event.PaymentSuccessEvent;
import com.ecommerce.paymentservice.domain.Payment;
import com.ecommerce.paymentservice.repository.PaymentRepository;
import com.ecommerce.paymentservice.service.PaymentGatewayService;
import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.support.Acknowledgment;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * PaymentEventConsumer — processes InventoryReservedEvent, initiates payment.
 *
 * INTERVIEW TALKING POINT — Circuit Breaker on Payment Gateway:
 *
 * PROBLEM: Payment gateway (Stripe/Razorpay) can be slow or unavailable
 * WITHOUT Circuit Breaker:
 * - Every Kafka message triggers a call to payment gateway
 * - Gateway is down → all calls timeout (e.g., 30s each)
 * - Consumer thread pool saturates → Kafka consumer lag grows
 * - Entire service becomes unresponsive
 *
 * WITH Circuit Breaker (Resilience4j):
 * - CLOSED: calls pass through normally
 * - After 50% failures in last 10 calls → OPEN
 * - OPEN: calls fail fast (no gateway call) → return failure event immediately
 * - After 30s → HALF_OPEN: allow 3 test calls to check recovery
 * - If test calls succeed → back to CLOSED
 *
 * GRACEFUL DEGRADATION:
 * When circuit OPEN → publish PaymentFailedEvent with retryable=true
 * → Order Service marks as PAYMENT_FAILED (can retry later)
 * → Inventory releases stock
 * → User notified to retry
 * → System remains operational for other orders
 *
 * INTERVIEW TALKING POINT — Idempotency in Payment:
 * - Store idempotencyKey = orderId in PAYMENTS table (UNIQUE constraint)
 * - If PaymentService receives same InventoryReservedEvent twice:
 *   → First attempt: processes payment, inserts with idempotencyKey=orderId
 *   → Second attempt: UNIQUE constraint violation → catch → skip (already processed)
 *   → Return success (from DB lookup)
 * This is CRITICAL for payment — never double-charge a customer!
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class PaymentEventConsumer {

    private final PaymentRepository paymentRepository;
    private final PaymentGatewayService paymentGatewayService;
    private final KafkaTemplate<String, Object> kafkaTemplate;

    @KafkaListener(
        topics = "inventory-reserved",
        groupId = "payment-service-group",
        containerFactory = "kafkaListenerContainerFactory"
    )
    @Transactional
    public void onInventoryReserved(ConsumerRecord<String, InventoryReservedEvent> record,
                                     Acknowledgment ack) {
        InventoryReservedEvent event = record.value();
        log.info("Processing InventoryReservedEvent: orderId={} eventId={}",
                event.getOrderId(), event.getEventId());

        try {
            // IDEMPOTENCY: Check if payment already exists for this order
            if (paymentRepository.existsByOrderId(event.getOrderId())) {
                log.warn("Payment already processed for orderId={} — idempotent skip",
                        event.getOrderId());
                ack.acknowledge();
                return;
            }

            processPaymentWithCircuitBreaker(event);
            ack.acknowledge();

        } catch (Exception ex) {
            log.error("Error processing InventoryReservedEvent for orderId={}: {}",
                    event.getOrderId(), ex.getMessage(), ex);
            throw ex;
        }
    }

    @CircuitBreaker(name = "payment-service", fallbackMethod = "paymentFallback")
    private void processPaymentWithCircuitBreaker(InventoryReservedEvent event) {
        // Simulate payment gateway call
        Payment payment = Payment.builder()
                .paymentId(UUID.randomUUID().toString())
                .orderId(event.getOrderId())
                .userId(event.getUserId())
                .amount(BigDecimal.valueOf(99.99)) // In real scenario: from order
                .currency("USD")
                .status(Payment.PaymentStatus.PENDING)
                .idempotencyKey(event.getOrderId()) // Prevent double-charge
                .createdAt(Instant.now())
                .build();

        paymentRepository.save(payment);

        // Call external payment gateway (wrapped by Circuit Breaker)
        PaymentGatewayService.PaymentResult result =
                paymentGatewayService.processPayment(
                        payment.getPaymentId(),
                        payment.getAmount(),
                        payment.getCurrency());

        if (result.success()) {
            payment.setStatus(Payment.PaymentStatus.SUCCESS);
            payment.setTransactionId(result.transactionId());
            payment.setProcessedAt(Instant.now());
            paymentRepository.save(payment);

            PaymentSuccessEvent successEvent = PaymentSuccessEvent.builder()
                    .eventId(UUID.randomUUID().toString())
                    .correlationId(event.getCorrelationId())
                    .occurredAt(Instant.now())
                    .sourceService("payment-service")
                    .orderId(event.getOrderId())
                    .userId(event.getUserId())
                    .paymentId(payment.getPaymentId())
                    .transactionId(result.transactionId())
                    .amountCharged(payment.getAmount())
                    .currency(payment.getCurrency())
                    .paidAt(Instant.now())
                    .build();

            kafkaTemplate.send("payment-success", event.getOrderId(), successEvent);
            log.info("Payment SUCCESS for orderId={} transactionId={}",
                    event.getOrderId(), result.transactionId());
        } else {
            publishPaymentFailed(event, payment, result.failureReason(), "GATEWAY_DECLINED", true);
        }
    }

    // Circuit Breaker fallback — called when circuit is OPEN or gateway throws exception
    private void paymentFallback(InventoryReservedEvent event, Throwable throwable) {
        log.error("Circuit OPEN — payment gateway unavailable for orderId={}: {}",
                event.getOrderId(), throwable.getMessage());

        Payment failedPayment = paymentRepository.findByOrderId(event.getOrderId())
                .orElse(Payment.builder()
                        .paymentId(UUID.randomUUID().toString())
                        .orderId(event.getOrderId())
                        .userId(event.getUserId())
                        .amount(BigDecimal.ZERO)
                        .currency("USD")
                        .idempotencyKey(event.getOrderId() + "-fallback")
                        .createdAt(Instant.now())
                        .build());

        failedPayment.setStatus(Payment.PaymentStatus.FAILED);
        paymentRepository.save(failedPayment);

        publishPaymentFailed(event, failedPayment,
                "Payment gateway temporarily unavailable", "SERVICE_UNAVAILABLE", true);
    }

    private void publishPaymentFailed(InventoryReservedEvent event, Payment payment,
                                       String reason, String code, boolean retryable) {
        PaymentFailedEvent failedEvent = PaymentFailedEvent.builder()
                .eventId(UUID.randomUUID().toString())
                .correlationId(event.getCorrelationId())
                .occurredAt(Instant.now())
                .sourceService("payment-service")
                .orderId(event.getOrderId())
                .userId(event.getUserId())
                .paymentId(payment.getPaymentId())
                .failureReason(reason)
                .failureCode(code)
                .failedAt(Instant.now())
                .retryable(retryable)
                .build();

        kafkaTemplate.send("payment-failed", event.getOrderId(), failedEvent);
        log.info("PaymentFailedEvent published for orderId={}", event.getOrderId());
    }
}
