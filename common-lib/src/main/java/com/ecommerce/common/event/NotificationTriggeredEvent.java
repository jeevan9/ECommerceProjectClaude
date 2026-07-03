package com.ecommerce.common.event;

import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.experimental.SuperBuilder;

import java.time.Instant;

/**
 * NotificationTriggeredEvent — published to: notification-triggered
 * Partition Key: userId (ensures all notifications for a user are ordered)
 *
 * INTERVIEW TALKING POINT:
 * - Decouples notification delivery from business logic
 * - Notification Service is a pure consumer — it never publishes back
 * - Different partition key (userId vs orderId) because notification ordering is per-user
 */
@Getter
@SuperBuilder
@NoArgsConstructor
@AllArgsConstructor
public class NotificationTriggeredEvent extends BaseEvent {

    private String userId;
    private String orderId;
    private NotificationType type;
    private NotificationChannel channel;
    private String subject;
    private String templateId;
    private String payload; // JSON string with template variables
    private Instant triggeredAt;

    public enum NotificationType {
        ORDER_CONFIRMED,
        PAYMENT_SUCCESS,
        PAYMENT_FAILED,
        ORDER_SHIPPED,
        ORDER_DELIVERED,
        INVENTORY_LOW
    }

    public enum NotificationChannel {
        EMAIL, SMS, PUSH
    }
}
