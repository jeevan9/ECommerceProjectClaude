package com.ecommerce.notificationservice.kafka;

import com.ecommerce.common.event.NotificationTriggeredEvent;
import com.ecommerce.common.event.PaymentFailedEvent;
import com.ecommerce.common.event.PaymentSuccessEvent;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.support.Acknowledgment;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.UUID;

/**
 * NotificationEventConsumer — listens to payment-success and payment-failed.
 *
 * INTERVIEW TALKING POINT — Notification Service Design:
 * - Pure consumer — never publishes business events back
 * - Single responsibility: send notifications (Email/SMS/Push)
 * - Decoupled from all other services via Kafka
 * - If notification fails: log + DLQ, but never fail the order flow
 * - Multiple channels: Email (transactional), SMS (urgent), Push (engagement)
 *
 * In production: integrate with:
 * - Email: AWS SES, SendGrid
 * - SMS: Twilio, AWS SNS
 * - Push: Firebase FCM, Apple APNs
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class NotificationEventConsumer {

    private final KafkaTemplate<String, Object> kafkaTemplate;

    @KafkaListener(topics = "payment-success", groupId = "notification-service-group")
    @Transactional
    public void onPaymentSuccess(ConsumerRecord<String, PaymentSuccessEvent> record,
                                  Acknowledgment ack) {
        PaymentSuccessEvent event = record.value();
        log.info("Sending payment confirmation notification for orderId={}", event.getOrderId());

        try {
            // Email notification
            sendNotification(event.getUserId(), event.getOrderId(),
                    NotificationTriggeredEvent.NotificationType.PAYMENT_SUCCESS,
                    NotificationTriggeredEvent.NotificationChannel.EMAIL,
                    "Order Confirmed - " + event.getOrderId(),
                    event.getCorrelationId());

            // SMS for high-value orders
            if (event.getAmountCharged() != null &&
                    event.getAmountCharged().doubleValue() > 100) {
                sendNotification(event.getUserId(), event.getOrderId(),
                        NotificationTriggeredEvent.NotificationType.ORDER_CONFIRMED,
                        NotificationTriggeredEvent.NotificationChannel.SMS,
                        "Order " + event.getOrderId() + " confirmed",
                        event.getCorrelationId());
            }

            ack.acknowledge();
        } catch (Exception ex) {
            log.error("Notification failed for orderId={}: {}", event.getOrderId(), ex.getMessage());
            // Don't rethrow — notification failure must not block order flow
            ack.acknowledge();
        }
    }

    @KafkaListener(topics = "payment-failed", groupId = "notification-service-group")
    @Transactional
    public void onPaymentFailed(ConsumerRecord<String, PaymentFailedEvent> record,
                                 Acknowledgment ack) {
        PaymentFailedEvent event = record.value();
        log.info("Sending payment failure notification for orderId={}", event.getOrderId());

        try {
            sendNotification(event.getUserId(), event.getOrderId(),
                    NotificationTriggeredEvent.NotificationType.PAYMENT_FAILED,
                    NotificationTriggeredEvent.NotificationChannel.EMAIL,
                    "Payment Failed for Order - " + event.getOrderId(),
                    event.getCorrelationId());

            ack.acknowledge();
        } catch (Exception ex) {
            log.error("Notification failed for orderId={}: {}", event.getOrderId(), ex.getMessage());
            ack.acknowledge();
        }
    }

    private void sendNotification(String userId, String orderId,
                                   NotificationTriggeredEvent.NotificationType type,
                                   NotificationTriggeredEvent.NotificationChannel channel,
                                   String subject,
                                   String correlationId) {

        // In production: call Email/SMS/Push service here
        // For this project: log and publish notification-triggered event for audit
        log.info("NOTIFICATION [{}] [{}] userId={} orderId={} subject={}",
                channel, type, userId, orderId, subject);

        NotificationTriggeredEvent notifEvent = NotificationTriggeredEvent.builder()
                .eventId(UUID.randomUUID().toString())
                .correlationId(correlationId)
                .occurredAt(Instant.now())
                .sourceService("notification-service")
                .userId(userId)
                .orderId(orderId)
                .type(type)
                .channel(channel)
                .subject(subject)
                .triggeredAt(Instant.now())
                .build();

        // Partition key = userId ensures all notifications for a user are ordered
        kafkaTemplate.send("notification-triggered", userId, notifEvent);
    }
}
