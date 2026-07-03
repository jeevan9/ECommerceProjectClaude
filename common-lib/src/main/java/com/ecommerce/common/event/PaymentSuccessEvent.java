package com.ecommerce.common.event;

import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.experimental.SuperBuilder;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * PaymentSuccessEvent — published to: payment-success
 * Consumed by: notification-service-group, order-service-group
 *
 * INTERVIEW TALKING POINT:
 * - Multiple consumer groups subscribe to the same topic
 * - Each group gets its own independent offset — no coordination needed
 * - Order Service updates order status to CONFIRMED
 * - Notification Service sends payment confirmation email/SMS
 */
@Getter
@SuperBuilder
@NoArgsConstructor
@AllArgsConstructor
public class PaymentSuccessEvent extends BaseEvent {

    private String orderId;
    private String userId;
    private String paymentId;
    private String transactionId;
    private BigDecimal amountCharged;
    private String currency;
    private String paymentMethod;
    private Instant paidAt;
}
