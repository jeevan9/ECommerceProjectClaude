package com.ecommerce.paymentservice.domain;

import jakarta.persistence.*;
import lombok.*;
import java.math.BigDecimal;
import java.time.Instant;

@Entity
@Table(name = "PAYMENTS", schema = "PAYMENT_SERVICE",
    indexes = {
        @Index(name = "IDX_PAYMENTS_ORDER", columnList = "ORDER_ID", unique = true),
        @Index(name = "IDX_PAYMENTS_STATUS", columnList = "STATUS"),
        @Index(name = "IDX_PAYMENTS_IDEMPOTENCY", columnList = "IDEMPOTENCY_KEY", unique = true)
    })
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class Payment {

    @Id
    @Column(name = "PAYMENT_ID", length = 36)
    private String paymentId;

    @Column(name = "ORDER_ID", nullable = false, unique = true, length = 36)
    private String orderId;

    @Column(name = "USER_ID", nullable = false)
    private String userId;

    @Column(name = "AMOUNT", nullable = false, precision = 12, scale = 2)
    private BigDecimal amount;

    @Column(name = "CURRENCY", length = 3)
    private String currency;

    @Enumerated(EnumType.STRING)
    @Column(name = "STATUS", nullable = false, length = 20)
    private PaymentStatus status;

    @Column(name = "TRANSACTION_ID", length = 100)
    private String transactionId;

    @Column(name = "PAYMENT_METHOD", length = 50)
    private String paymentMethod;

    /**
     * IDEMPOTENCY KEY — prevents double-charging.
     * UNIQUE constraint ensures only one payment per orderId can exist.
     * If payment gateway sends same event twice, second INSERT fails gracefully.
     */
    @Column(name = "IDEMPOTENCY_KEY", nullable = false, unique = true, length = 100)
    private String idempotencyKey;

    @Column(name = "FAILURE_REASON", length = 500)
    private String failureReason;

    @Column(name = "GATEWAY_RESPONSE", length = 2000)
    private String gatewayResponse; // JSON response from payment gateway

    @Column(name = "CREATED_AT")
    private Instant createdAt;

    @Column(name = "PROCESSED_AT")
    private Instant processedAt;

    public enum PaymentStatus {
        PENDING, SUCCESS, FAILED, REFUNDED
    }
}
