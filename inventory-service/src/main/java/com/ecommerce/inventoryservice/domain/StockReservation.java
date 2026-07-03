package com.ecommerce.inventoryservice.domain;

import jakarta.persistence.*;
import lombok.*;
import java.time.Instant;

@Entity
@Table(name = "STOCK_RESERVATIONS", schema = "INVENTORY_SERVICE",
    indexes = {
        @Index(name = "IDX_RESERVATION_ORDER", columnList = "ORDER_ID"),
        @Index(name = "IDX_RESERVATION_STATUS", columnList = "STATUS")
    })
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class StockReservation {

    @Id
    @Column(name = "RESERVATION_ID", length = 36)
    private String reservationId;

    @Column(name = "ORDER_ID", nullable = false, length = 36)
    private String orderId;

    @Column(name = "PRODUCT_ID", nullable = false)
    private Long productId;

    @Column(name = "QUANTITY_RESERVED", nullable = false)
    private Integer quantityReserved;

    @Enumerated(EnumType.STRING)
    @Column(name = "STATUS", nullable = false, length = 20)
    private ReservationStatus status;

    @Column(name = "RESERVED_AT")
    private Instant reservedAt;

    @Column(name = "RELEASED_AT")
    private Instant releasedAt;

    @Column(name = "CONFIRMED_AT")
    private Instant confirmedAt;

    public enum ReservationStatus {
        RESERVED, RELEASED, CONFIRMED
    }
}
