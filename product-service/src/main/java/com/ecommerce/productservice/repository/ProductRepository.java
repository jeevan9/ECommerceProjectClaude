package com.ecommerce.productservice.repository;

import com.ecommerce.productservice.domain.Product;
import com.ecommerce.productservice.domain.Product.ProductStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

@Repository
public interface ProductRepository extends JpaRepository<Product, Long> {

    Optional<Product> findBySku(String sku);

    boolean existsBySku(String sku);

    /**
     * Paginated product listing with optional filters.
     *
     * FIX 1: Use p.category.categoryId (dot-path from root) instead of alias c.categoryId.
     *         FETCH join aliases are not accessible in WHERE clauses in JPQL.
     *
     * FIX 2: Provide explicit countQuery. When JOIN FETCH is present on a Page query,
     *         Hibernate cannot auto-generate the COUNT query — must supply it manually.
     *         The count query uses a plain LEFT JOIN (no FETCH) for correctness.
     */
    @Query(value = "SELECT p FROM Product p LEFT JOIN FETCH p.category LEFT JOIN FETCH p.images " +
                   "WHERE (:categoryId IS NULL OR p.category.categoryId = :categoryId) " +
                   "AND (:status IS NULL OR p.status = :status) " +
                   "AND (:minPrice IS NULL OR p.price >= :minPrice) " +
                   "AND (:maxPrice IS NULL OR p.price <= :maxPrice)",
           countQuery = "SELECT COUNT(p) FROM Product p LEFT JOIN p.category " +
                        "WHERE (:categoryId IS NULL OR p.category.categoryId = :categoryId) " +
                        "AND (:status IS NULL OR p.status = :status) " +
                        "AND (:minPrice IS NULL OR p.price >= :minPrice) " +
                        "AND (:maxPrice IS NULL OR p.price <= :maxPrice)")
    Page<Product> findByFilters(
            @Param("categoryId") Long categoryId,
            @Param("status") ProductStatus status,
            @Param("minPrice") BigDecimal minPrice,
            @Param("maxPrice") BigDecimal maxPrice,
            Pageable pageable);


    /**
     * Hot products — featured and most-viewed active products.
     * Used for Redis hot-products cache population.
     */
    @Query("SELECT p FROM Product p LEFT JOIN FETCH p.category LEFT JOIN FETCH p.images " +
           "WHERE p.status = 'ACTIVE' AND p.featured = true " +
           "ORDER BY p.viewCount DESC")
    List<Product> findHotProducts(Pageable pageable);

    @Query("SELECT p FROM Product p LEFT JOIN FETCH p.category WHERE p.status = 'ACTIVE' " +
           "AND p.category.categoryId = :categoryId ORDER BY p.viewCount DESC")
    List<Product> findActiveProductsByCategoryId(@Param("categoryId") Long categoryId, Pageable pageable);

    @Query("SELECT COUNT(p) FROM Product p WHERE p.category.categoryId = :categoryId")
    long countByCategoryId(@Param("categoryId") Long categoryId);
}
