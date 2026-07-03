package com.ecommerce.common.event;

import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.experimental.SuperBuilder;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * PaymentFailedEvent — published to: payment-failed
 * Consumed by: notification-service-group, order-service-group, inventory-service-group
 *
 * INTERVIEW TALKING POINT:
 * - Saga compensating transaction: payment failure triggers inventory release
 * - Order Service marks order as PAYMENT_FAILED
 * - Inventory Service releases reserved stock (rollback)
 * - Notification Service sends failure alert to user
 * - This implements the CHOREOGRAPHY-based Saga pattern
 */
@Getter
@SuperBuilder
@NoArgsConstructor
@AllArgsConstructor
public class PaymentFailedEvent extends BaseEvent {

    private String orderId;
    private String userId;
    private String paymentId;
    private BigDecimal attemptedAmount;
    private String failureReason;
    private String failureCode;
    private Instant failedAt;
    private boolean retryable;
}
