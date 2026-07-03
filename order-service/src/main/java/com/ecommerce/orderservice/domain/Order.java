package com.ecommerce.orderservice.domain;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/**
 * Order entity — the central domain object of the entire platform.
 *
 * INTERVIEW TALKING POINT — Order State Machine:
 *
 * PENDING → INVENTORY_RESERVED → PAYMENT_PENDING → CONFIRMED → SHIPPED → DELIVERED
 *                              ↓                 ↓
 *                       INVENTORY_FAILED   PAYMENT_FAILED
 *                              ↓                 ↓
 *                          CANCELLED          CANCELLED
 *
 * This is the CHOREOGRAPHY-based Saga pattern:
 * - Each service reacts to events and publishes its own events
 * - No central orchestrator needed
 * - PRO: Loose coupling, each service is independent
 * - CON: Harder to visualize overall flow, distributed tracing required
 *
 * Alternative: ORCHESTRATION-based Saga (e.g., Temporal, AWS Step Functions)
 * - Central orchestrator controls the flow
 * - PRO: Easier to reason about, centralized error handling
 * - CON: Single point of failure, tight coupling
 *
 * For interview: recommend Choreography for simple flows, Orchestration for complex
 *
 * INTERVIEW TALKING POINT — Optimistic Locking on Order:
 * - Multiple status update events can arrive in quick succession
 * - Without @Version: LOST UPDATE problem — last write wins, intermediate states lost
 * - With @Version: only one concurrent update succeeds, others retry
 */
@Entity
@Table(
    name = "ORDERS",
    schema = "ORDER_SERVICE",
    indexes = {
        @Index(name = "IDX_ORDERS_USER_ID", columnList = "USER_ID"),
        @Index(name = "IDX_ORDERS_STATUS", columnList = "STATUS"),
        @Index(name = "IDX_ORDERS_CREATED_AT", columnList = "CREATED_AT"),
        @Index(name = "IDX_ORDERS_USER_STATUS", columnList = "USER_ID,STATUS")
    }
)
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@EqualsAndHashCode(of = "orderId")
@ToString(exclude = "items")
public class Order {

    @Id
    @Column(name = "ORDER_ID", length = 36)
    private String orderId;  // UUID string — globally unique, no sequence needed for distributed systems

    @Column(name = "USER_ID", nullable = false)
    private Long userId;

    @Enumerated(EnumType.STRING)
    @Column(name = "STATUS", nullable = false, length = 30)
    @Builder.Default
    private OrderStatus status = OrderStatus.PENDING;

    @Column(name = "SUBTOTAL", nullable = false, precision = 12, scale = 2)
    private BigDecimal subtotal;

    @Column(name = "TAX_AMOUNT", precision = 12, scale = 2)
    @Builder.Default
    private BigDecimal taxAmount = BigDecimal.ZERO;

    @Column(name = "SHIPPING_AMOUNT", precision = 12, scale = 2)
    @Builder.Default
    private BigDecimal shippingAmount = BigDecimal.ZERO;

    @Column(name = "TOTAL_AMOUNT", nullable = false, precision = 12, scale = 2)
    private BigDecimal totalAmount;

    @Column(name = "CURRENCY", length = 3)
    @Builder.Default
    private String currency = "USD";

    @Column(name = "SHIPPING_STREET", length = 255)
    private String shippingStreet;

    @Column(name = "SHIPPING_CITY", length = 100)
    private String shippingCity;

    @Column(name = "SHIPPING_STATE", length = 100)
    private String shippingState;

    @Column(name = "SHIPPING_COUNTRY", length = 100)
    private String shippingCountry;

    @Column(name = "SHIPPING_ZIP", length = 20)
    private String shippingZip;

    @Column(name = "PAYMENT_ID", length = 100)
    private String paymentId;

    @Column(name = "CANCELLATION_REASON", length = 500)
    private String cancellationReason;

    @Version
    @Column(name = "VERSION", nullable = false)
    private Long version;

    @CreationTimestamp
    @Column(name = "CREATED_AT", nullable = false, updatable = false)
    private Instant createdAt;

    @UpdateTimestamp
    @Column(name = "UPDATED_AT", nullable = false)
    private Instant updatedAt;

    @OneToMany(mappedBy = "order", cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.EAGER)
    @Builder.Default
    private List<OrderItem> items = new ArrayList<>();

    @OneToMany(mappedBy = "order", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("changedAt DESC")
    @Builder.Default
    private List<OrderStatusHistory> statusHistory = new ArrayList<>();

    // =================== Business Logic ===================

    public void transitionTo(OrderStatus newStatus, String reason) {
        OrderStatusHistory history = OrderStatusHistory.builder()
                .order(this)
                .previousStatus(this.status)
                .newStatus(newStatus)
                .reason(reason)
                .changedAt(Instant.now())
                .build();
        this.statusHistory.add(history);
        this.status = newStatus;
    }

    public boolean canTransitionTo(OrderStatus targetStatus) {
        return switch (this.status) {
            case PENDING -> targetStatus == OrderStatus.INVENTORY_RESERVED
                        || targetStatus == OrderStatus.INVENTORY_FAILED
                        || targetStatus == OrderStatus.CANCELLED;
            case INVENTORY_RESERVED -> targetStatus == OrderStatus.PAYMENT_PENDING
                                    || targetStatus == OrderStatus.CANCELLED;
            case PAYMENT_PENDING -> targetStatus == OrderStatus.CONFIRMED
                                 || targetStatus == OrderStatus.PAYMENT_FAILED;
            case PAYMENT_FAILED -> targetStatus == OrderStatus.CANCELLED;
            case CONFIRMED -> targetStatus == OrderStatus.SHIPPED;
            case SHIPPED -> targetStatus == OrderStatus.DELIVERED;
            default -> false;
        };
    }

    public void addItem(OrderItem item) {
        item.setOrder(this);
        this.items.add(item);
    }

    public enum OrderStatus {
        PENDING,
        INVENTORY_RESERVED,
        INVENTORY_FAILED,
        PAYMENT_PENDING,
        PAYMENT_FAILED,
        CONFIRMED,
        SHIPPED,
        DELIVERED,
        CANCELLED
    }
}
