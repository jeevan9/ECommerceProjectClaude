package com.ecommerce.orderservice.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.util.List;

public class OrderDTOs {

    // NOTE: @NoArgsConstructor + @AllArgsConstructor required alongside @Builder
    // so that Jackson can deserialize incoming JSON into these request classes.

    @Getter
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class CreateOrderRequest {

        @NotEmpty(message = "Order must contain at least one item")
        @Valid
        private List<OrderItemRequest> items;

        @NotNull(message = "Shipping address is required")
        @Valid
        private ShippingAddressRequest shippingAddress;
    }

    @Getter
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class OrderItemRequest {

        @NotNull
        @Positive
        private Long productId;

        @NotBlank
        private String productName;

        private String sku;

        @NotNull
        @Min(value = 1, message = "Quantity must be at least 1")
        @Max(value = 100, message = "Quantity cannot exceed 100")
        private Integer quantity;

        @NotNull
        @DecimalMin(value = "0.01")
        @Digits(integer = 10, fraction = 2)
        private BigDecimal unitPrice;
    }

    @Getter
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class ShippingAddressRequest {
        @NotBlank
        private String street;

        @NotBlank
        private String city;

        private String state;

        @NotBlank
        private String country;

        private String zipCode;
    }

    // ========== Response DTOs ==========

    @Getter
    @Builder
    public static class OrderResponse {
        private String orderId;
        private Long userId;
        private String status;
        private BigDecimal subtotal;
        private BigDecimal taxAmount;
        private BigDecimal shippingAmount;
        private BigDecimal totalAmount;
        private String currency;
        private String paymentId;
        private List<OrderItemResponse> items;
        private String createdAt;
        private String updatedAt;
    }

    @Getter
    @Builder
    public static class OrderItemResponse {
        private Long itemId;
        private Long productId;
        private String productName;
        private String sku;
        private Integer quantity;
        private BigDecimal unitPrice;
        private BigDecimal subtotal;
    }
}
