package com.ecommerce.inventoryservice.domain;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.Instant;

/**
 * Inventory entity — tracks stock levels per product.
 *
 * INTERVIEW TALKING POINT — PESSIMISTIC LOCKING for Inventory:
 *
 * WHY PESSIMISTIC here, not OPTIMISTIC?
 * - Inventory has HIGH CONTENTION: multiple orders can try to reserve the same product simultaneously
 * - Flash sale scenario: 1000 concurrent requests for 10 items in stock
 * - With OPTIMISTIC: 990+ threads get OptimisticLockException → massive retry storm
 * - With PESSIMISTIC (SELECT FOR UPDATE): DB serializes access → safe, predictable
 *
 * PESSIMISTIC_WRITE → SELECT ... FOR UPDATE (Oracle)
 * - Locks the row for the duration of the transaction
 * - Other transactions wait → no overselling
 * - DOWNSIDE: Lock contention, potential deadlocks
 *
 * ALTERNATIVE for high throughput: Redis DECR atomic operation
 * - Redis DECR is atomic and single-threaded
 * - Reserve stock in Redis first (fast), then sync to Oracle async
 * - PRO: Sub-millisecond, no DB contention
 * - CON: Redis is not the source of truth (eventual consistency with DB)
 *
 * RECOMMENDED INTERVIEW ANSWER:
 * "For correctness: Pessimistic locking on Oracle
 *  For scale: Redis atomic DECR with Oracle as source of truth via Kafka event"
 */
@Entity
@Table(
    name = "INVENTORY",
    schema = "INVENTORY_SERVICE",
    indexes = {
        @Index(name = "IDX_INVENTORY_PRODUCT", columnList = "PRODUCT_ID", unique = true),
        @Index(name = "IDX_INVENTORY_QUANTITY", columnList = "AVAILABLE_QUANTITY")
    }
)
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@EqualsAndHashCode(of = "inventoryId")
public class Inventory {

    @Id
    @GeneratedValue(strategy = GenerationType.SEQUENCE, generator = "inventory_seq")
    @SequenceGenerator(name = "inventory_seq",
        sequenceName = "INVENTORY_SERVICE.INVENTORY_SEQ", allocationSize = 10)
    @Column(name = "INVENTORY_ID")
    private Long inventoryId;

    @Column(name = "PRODUCT_ID", nullable = false, unique = true)
    private Long productId;

    @Column(name = "TOTAL_QUANTITY", nullable = false)
    private Integer totalQuantity;

    @Column(name = "AVAILABLE_QUANTITY", nullable = false)
    private Integer availableQuantity;

    @Column(name = "RESERVED_QUANTITY", nullable = false)
    @Builder.Default
    private Integer reservedQuantity = 0;

    @Column(name = "LOW_STOCK_THRESHOLD", nullable = false)
    @Builder.Default
    private Integer lowStockThreshold = 10;

    @Column(name = "REORDER_POINT")
    @Builder.Default
    private Integer reorderPoint = 20;

    @Version
    @Column(name = "VERSION", nullable = false)
    private Long version;

    @UpdateTimestamp
    @Column(name = "UPDATED_AT")
    private Instant updatedAt;

    // =================== Business Logic ===================

    public boolean hasAvailableStock(int requiredQuantity) {
        return this.availableQuantity >= requiredQuantity;
    }

    public void reserve(int quantity) {
        if (!hasAvailableStock(quantity)) {
            throw new com.ecommerce.common.exception.BusinessException(
                "INSUFFICIENT_STOCK",
                String.format("Insufficient stock for product %d. Available: %d, Requested: %d",
                    productId, availableQuantity, quantity));
        }
        this.availableQuantity -= quantity;
        this.reservedQuantity += quantity;
    }

    public void release(int quantity) {
        int toRelease = Math.min(quantity, this.reservedQuantity);
        this.reservedQuantity -= toRelease;
        this.availableQuantity += toRelease;
    }

    public void confirm(int quantity) {
        // Stock confirmed sold — reduce total and reserved
        int toConfirm = Math.min(quantity, this.reservedQuantity);
        this.reservedQuantity -= toConfirm;
        this.totalQuantity -= toConfirm;
    }

    public boolean isLowStock() {
        return this.availableQuantity <= this.lowStockThreshold;
    }
}
