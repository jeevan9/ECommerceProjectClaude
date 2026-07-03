package com.ecommerce.inventoryservice.repository;

import com.ecommerce.inventoryservice.domain.Inventory;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Optional;

/**
 * Inventory Repository with Pessimistic Locking.
 *
 * INTERVIEW TALKING POINT — @Lock(PESSIMISTIC_WRITE):
 * - Generates: SELECT * FROM INVENTORY WHERE PRODUCT_ID = ? FOR UPDATE
 * - Row is locked until the transaction commits or rolls back
 * - Concurrent requests queue at the DB level — no overselling possible
 * - Oracle supports: SELECT FOR UPDATE, SELECT FOR UPDATE SKIP LOCKED (for queuing systems)
 * - SKIP LOCKED: useful when you want to process any available item, not wait for a specific one
 *   Example: ORDER FULFILLMENT QUEUE — grab next unlocked order
 */
@Repository
public interface InventoryRepository extends JpaRepository<Inventory, Long> {

    Optional<Inventory> findByProductId(Long productId);

    /**
     * PESSIMISTIC_WRITE: SELECT ... FOR UPDATE
     * Locks the inventory row for the current transaction.
     * Used during stock reservation to prevent concurrent overselling.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT i FROM Inventory i WHERE i.productId = :productId")
    Optional<Inventory> findByProductIdForUpdate(@Param("productId") Long productId);

    @Query("SELECT i FROM Inventory i WHERE i.availableQuantity <= i.lowStockThreshold")
    java.util.List<Inventory> findLowStockItems();
}
