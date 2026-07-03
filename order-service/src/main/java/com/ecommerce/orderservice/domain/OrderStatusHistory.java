package com.ecommerce.orderservice.domain;

import jakarta.persistence.*;
import lombok.*;
import java.time.Instant;

@Entity
@Table(name = "ORDER_STATUS_HISTORY", schema = "ORDER_SERVICE",
    indexes = @Index(name = "IDX_STATUS_HISTORY_ORDER", columnList = "ORDER_ID"))
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class OrderStatusHistory {

    @Id
    @GeneratedValue(strategy = GenerationType.SEQUENCE, generator = "status_history_seq")
    @SequenceGenerator(name = "status_history_seq",
        sequenceName = "ORDER_SERVICE.ORDER_STATUS_HISTORY_SEQ", allocationSize = 10)
    @Column(name = "HISTORY_ID")
    private Long historyId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "ORDER_ID", nullable = false)
    private Order order;

    @Enumerated(EnumType.STRING)
    @Column(name = "PREVIOUS_STATUS", length = 30)
    private Order.OrderStatus previousStatus;

    @Enumerated(EnumType.STRING)
    @Column(name = "NEW_STATUS", nullable = false, length = 30)
    private Order.OrderStatus newStatus;

    @Column(name = "REASON", length = 500)
    private String reason;

    @Column(name = "CHANGED_AT", nullable = false)
    private Instant changedAt;
}
