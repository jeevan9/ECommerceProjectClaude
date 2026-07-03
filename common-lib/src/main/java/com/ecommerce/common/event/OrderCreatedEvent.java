package com.ecommerce.common.event;

import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.experimental.SuperBuilder;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

/**
 * OrderCreatedEvent — published to Kafka topic: order-created
 *
 * PARTITION KEY: orderId
 * Rationale: All events for the same order go to the same partition,
 * guaranteeing ordering for downstream consumers (Inventory, Payment).
 *
 * INTERVIEW TALKING POINT:
 * - Order lifecycle events (created → inventory-reserved → payment) must be ordered
 * - Using orderId as partition key ensures all events for an order are sequentially processed
 * - Consumers: inventory-service-group (reserve stock)
 */
@Getter
@SuperBuilder
@NoArgsConstructor
@AllArgsConstructor
public class OrderCreatedEvent extends BaseEvent {

    private String orderId;
    private String userId;
    private List<OrderItem> items;
    private BigDecimal totalAmount;
    private String currency;
    private ShippingAddress shippingAddress;
    private Instant orderPlacedAt;

    @Getter
    @NoArgsConstructor
    @AllArgsConstructor
    public static class OrderItem {
        private String productId;
        private String productName;
        private int quantity;
        private BigDecimal unitPrice;
        private BigDecimal subtotal;
    }

    @Getter
    @NoArgsConstructor
    @AllArgsConstructor
    public static class ShippingAddress {
        private String street;
        private String city;
        private String state;
        private String country;
        private String zipCode;
    }
}
