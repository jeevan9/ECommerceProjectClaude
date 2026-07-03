package com.ecommerce.productservice.dto;

import jakarta.validation.constraints.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import java.math.BigDecimal;
import java.util.List;

public class ProductDTOs {

    // ========== Request DTOs ==========
    // NOTE: @NoArgsConstructor + @AllArgsConstructor are required alongside @Builder
    // so that Jackson can deserialize JSON into these classes (Jackson needs no-args constructor).

    @Getter
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class CreateProductRequest {

        @NotBlank(message = "SKU is required")
        @Size(max = 100)
        private String sku;

        @NotBlank(message = "Product name is required")
        @Size(min = 2, max = 255)
        private String name;

        @Size(max = 2000)
        private String description;

        @NotNull(message = "Price is required")
        @DecimalMin(value = "0.01", message = "Price must be greater than 0")
        @Digits(integer = 10, fraction = 2)
        private BigDecimal price;

        @Digits(integer = 10, fraction = 2)
        private BigDecimal originalPrice;

        @NotNull(message = "Category ID is required")
        @Positive
        private Long categoryId;

        @Size(max = 100)
        private String brand;

        private BigDecimal weightKg;

        private boolean featured;
    }

    @Getter
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class UpdateProductRequest {

        @Size(min = 2, max = 255)
        private String name;

        @Size(max = 2000)
        private String description;

        @DecimalMin(value = "0.01")
        @Digits(integer = 10, fraction = 2)
        private BigDecimal price;

        @Digits(integer = 10, fraction = 2)
        private BigDecimal originalPrice;

        private Long categoryId;
        private String brand;
        private BigDecimal weightKg;
        private String status;  // ACTIVE, INACTIVE, OUT_OF_STOCK
        private Boolean featured;
    }

    @Getter
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class ProductSearchRequest {
        private String keyword;
        private Long categoryId;
        private BigDecimal minPrice;
        private BigDecimal maxPrice;
        private String brand;
        private String status;
        private String sortBy;    // price, name, createdAt
        private String sortDir;   // asc, desc
        private int page;
        private int size;
    }

    // ========== Response DTOs ==========

    @Getter
    @Builder
    public static class ProductResponse implements Serializable {
        private Long productId;
        private String sku;
        private String name;
        private String description;
        private BigDecimal price;
        private BigDecimal originalPrice;
        private BigDecimal discountPercentage;
        private String currency;
        private CategoryInfo category;
        private String brand;
        private String status;
        private boolean featured;
        private Long viewCount;
        private List<String> imageUrls;
        private String createdAt;
        private String updatedAt;
    }

    @Getter
    @Builder
    public static class CategoryInfo implements Serializable {
        private Long categoryId;
        private String name;
        private String slug;
    }

    @Getter
    @Builder
    public static class PagedProductResponse {
        private List<ProductResponse> content;
        private int page;
        private int size;
        private long totalElements;
        private int totalPages;
        private boolean last;
    }
}
