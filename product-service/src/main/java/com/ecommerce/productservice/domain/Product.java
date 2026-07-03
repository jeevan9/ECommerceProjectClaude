package com.ecommerce.productservice.domain;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/**
 * Product entity — catalog aggregate root.
 *
 * INTERVIEW TALKING POINT — Database Indexing Strategy:
 * - IDX_PRODUCTS_CATEGORY: supports "list products by category" (most common query)
 * - IDX_PRODUCTS_STATUS: fast active product scans (most queries filter by ACTIVE)
 * - IDX_PRODUCTS_PRICE: supports price-range filtering, sorting
 * - Composite index (STATUS, CATEGORY_ID): covers the most common compound filter
 * - INTERVIEW Q: Why not index every column?
 *   ANS: Each index adds write overhead (INSERT/UPDATE must update all indexes).
 *        Index only columns used in WHERE, ORDER BY, JOIN conditions.
 *
 * INTERVIEW TALKING POINT — Price Precision:
 * - BigDecimal with DECIMAL(12,2): max price = 9,999,999,999.99
 * - NEVER use float/double for money — floating point rounding errors
 * - E.g.: 0.1 + 0.2 = 0.30000000000000004 in IEEE 754 double
 */
@Entity
@Table(
    name = "PRODUCTS",
    schema = "PRODUCT_SERVICE",
    indexes = {
        @Index(name = "IDX_PRODUCTS_CATEGORY", columnList = "CATEGORY_ID"),
        @Index(name = "IDX_PRODUCTS_STATUS", columnList = "STATUS"),
        @Index(name = "IDX_PRODUCTS_PRICE", columnList = "PRICE"),
        @Index(name = "IDX_PRODUCTS_STATUS_CATEGORY", columnList = "STATUS,CATEGORY_ID")
    }
)
@JsonIgnoreProperties({"hibernateLazyInitializer", "handler"})
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@EqualsAndHashCode(of = "productId")
@ToString(exclude = "images")
public class Product {

    @Id
    @GeneratedValue(strategy = GenerationType.SEQUENCE, generator = "products_seq")
    @SequenceGenerator(name = "products_seq", sequenceName = "PRODUCT_SERVICE.PRODUCTS_SEQ", allocationSize = 50)
    @Column(name = "PRODUCT_ID")
    private Long productId;

    @Column(name = "SKU", nullable = false, unique = true, length = 100)
    private String sku;

    @Column(name = "NAME", nullable = false, length = 255)
    private String name;

    @Column(name = "DESCRIPTION", length = 2000)
    private String description;

    @Column(name = "PRICE", nullable = false, precision = 12, scale = 2)
    private BigDecimal price;

    @Column(name = "ORIGINAL_PRICE", precision = 12, scale = 2)
    private BigDecimal originalPrice;  // For displaying discount percentage

    @Column(name = "CURRENCY", length = 3)
    @Builder.Default
    private String currency = "USD";

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "CATEGORY_ID")
    private Category category;

    @Column(name = "BRAND", length = 100)
    private String brand;

    @Column(name = "WEIGHT_KG", columnDefinition = "NUMBER")
    private BigDecimal weightKg;

    @Enumerated(EnumType.STRING)
    @Column(name = "STATUS", nullable = false, length = 20)
    @Builder.Default
    private ProductStatus status = ProductStatus.ACTIVE;

    @Column(name = "IS_FEATURED")
    @Builder.Default
    private boolean featured = false;

    @Column(name = "VIEW_COUNT")
    @Builder.Default
    private Long viewCount = 0L;

    @Version
    @Column(name = "VERSION", nullable = false)
    @Builder.Default
    private Long version = 0L;

    @CreationTimestamp
    @Column(name = "CREATED_AT", nullable = false, updatable = false)
    private Instant createdAt;

    @UpdateTimestamp
    @Column(name = "UPDATED_AT", nullable = false)
    private Instant updatedAt;

    @OneToMany(mappedBy = "product", cascade = CascadeType.ALL, orphanRemoval = true)
    @Builder.Default
    private List<ProductImage> images = new ArrayList<>();

    public enum ProductStatus {
        ACTIVE, INACTIVE, OUT_OF_STOCK, DISCONTINUED
    }

    public void incrementViewCount() {
        this.viewCount++;
    }

    public boolean isAvailable() {
        return ProductStatus.ACTIVE == this.status;
    }

    public BigDecimal getDiscountPercentage() {
        if (originalPrice != null && originalPrice.compareTo(BigDecimal.ZERO) > 0
                && price.compareTo(originalPrice) < 0) {
            return originalPrice.subtract(price)
                    .multiply(BigDecimal.valueOf(100))
                    .divide(originalPrice, 2, java.math.RoundingMode.HALF_UP);
        }
        return BigDecimal.ZERO;
    }
}
