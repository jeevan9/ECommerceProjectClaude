package com.ecommerce.common.event;

import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.experimental.SuperBuilder;

import java.time.Instant;
import java.util.List;

/**
 * InventoryReservedEvent — published to: inventory-reserved
 * Consumed by: payment-service-group
 *
 * Published when Inventory Service successfully reserves all items in an order.
 * Payment Service listens and initiates charge.
 */
@Getter
@SuperBuilder
@NoArgsConstructor
@AllArgsConstructor
public class InventoryReservedEvent extends BaseEvent {

    private String orderId;
    private String userId;
    private List<ReservationDetail> reservations;
    private Instant reservedAt;

    @Getter
    @NoArgsConstructor
    @AllArgsConstructor
    public static class ReservationDetail {
        private String productId;
        private int quantityReserved;
        private String reservationId;
    }
}
