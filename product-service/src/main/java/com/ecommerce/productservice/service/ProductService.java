package com.ecommerce.productservice.service;

import com.ecommerce.common.exception.BusinessException;
import com.ecommerce.common.exception.ResourceNotFoundException;
import com.ecommerce.productservice.cache.ProductCacheManager;
import com.ecommerce.productservice.domain.Category;
import com.ecommerce.productservice.domain.Product;
import com.ecommerce.productservice.dto.ProductDTOs;
import com.ecommerce.productservice.repository.CategoryRepository;
import com.ecommerce.productservice.repository.ProductRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.ecommerce.productservice.domain.Product;
import com.ecommerce.productservice.domain.Product.ProductStatus;
import java.util.List;
import java.util.stream.Collectors;

/**
 * ProductService — business logic for product catalog with Cache Aside pattern.
 *
 * INTERVIEW TALKING POINT — Cache Aside Implementation:
 *
 * getProduct():
 * 1. Check Redis → HIT: return immediately (microseconds latency)
 * 2. MISS: query Oracle → map to DTO → store in Redis → return
 *
 * updateProduct():
 * 1. Update Oracle (source of truth)
 * 2. Evict Redis cache (invalidation)
 * 3. Next getProduct() will re-populate from fresh DB data
 *
 * WHY evict instead of update cache on write?
 * - Avoids cache poisoning: if DB transaction rolls back but cache was updated, inconsistency
 * - Simpler correctness guarantees
 * - The cost of one extra DB read (cache miss after invalidation) is acceptable
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ProductService {

    private final ProductRepository productRepository;
    private final CategoryRepository categoryRepository;
    private final ProductCacheManager cacheManager;

    @Transactional
    public ProductDTOs.ProductResponse createProduct(ProductDTOs.CreateProductRequest request) {
        if (productRepository.existsBySku(request.getSku())) {
            throw new BusinessException("SKU_ALREADY_EXISTS",
                "Product with SKU '" + request.getSku() + "' already exists");
        }

        Category category = categoryRepository.findById(request.getCategoryId())
                .orElseThrow(() -> new ResourceNotFoundException("Category",
                    String.valueOf(request.getCategoryId())));

        Product product = Product.builder()
                .sku(request.getSku())
                .name(request.getName())
                .description(request.getDescription())
                .price(request.getPrice())
                .originalPrice(request.getOriginalPrice())
                .category(category)
                .brand(request.getBrand())
                .weightKg(request.getWeightKg())
                .featured(request.isFeatured())
                .build();

        Product saved = productRepository.save(product);
        log.info("Created product: {} SKU: {}", saved.getProductId(), saved.getSku());

        // Hot products cache might be stale now — evict it
        if (request.isFeatured()) {
            cacheManager.evictAllProductCaches();
        }

        return toProductResponse(saved);
    }

    @Transactional(readOnly = true)
    public ProductDTOs.ProductResponse getProduct(Long productId) {
        // 1. Cache Aside — check Redis first
        return cacheManager.getProductDetail(productId)
                .orElseGet(() -> {
                    // 2. Cache MISS → query DB
                    Product product = productRepository.findById(productId)
                            .orElseThrow(() -> new ResourceNotFoundException("Product",
                                String.valueOf(productId)));

                    ProductDTOs.ProductResponse response = toProductResponse(product);

                    // 3. Populate cache
                    cacheManager.putProductDetail(productId, response);
                    return response;
                });
    }

    @Transactional
    public ProductDTOs.ProductResponse updateProduct(Long productId,
                                                      ProductDTOs.UpdateProductRequest request) {
        Product product = productRepository.findById(productId)
                .orElseThrow(() -> new ResourceNotFoundException("Product", String.valueOf(productId)));

        if (request.getName() != null) product.setName(request.getName());
        if (request.getDescription() != null) product.setDescription(request.getDescription());
        if (request.getPrice() != null) product.setPrice(request.getPrice());
        if (request.getOriginalPrice() != null) product.setOriginalPrice(request.getOriginalPrice());
        if (request.getBrand() != null) product.setBrand(request.getBrand());
        if (request.getWeightKg() != null) product.setWeightKg(request.getWeightKg());
        if (request.getFeatured() != null) product.setFeatured(request.getFeatured());
        if (request.getStatus() != null) {
            product.setStatus(Product.ProductStatus.valueOf(request.getStatus()));
        }
        if (request.getCategoryId() != null) {
            Category category = categoryRepository.findById(request.getCategoryId())
                    .orElseThrow(() -> new ResourceNotFoundException("Category",
                        String.valueOf(request.getCategoryId())));
            product.setCategory(category);
        }

        Product updated = productRepository.save(product);

        // Cache invalidation — CRITICAL STEP
        cacheManager.evictProductDetail(productId);
        log.info("Updated product {} and evicted cache", productId);

        return toProductResponse(updated);
    }

    @Transactional
    public void deleteProduct(Long productId) {
        if (!productRepository.existsById(productId)) {
            throw new ResourceNotFoundException("Product", String.valueOf(productId));
        }
        productRepository.deleteById(productId);
        cacheManager.evictProductDetail(productId);
        log.info("Deleted product {}", productId);
    }

    @Transactional(readOnly = true)
    public ProductDTOs.PagedProductResponse searchProducts(ProductDTOs.ProductSearchRequest request) {
        Sort sort = buildSort(request.getSortBy(), request.getSortDir());
        PageRequest pageable = PageRequest.of(
            Math.max(0, request.getPage()),
            Math.min(100, Math.max(1, request.getSize())),
            sort);

        // Convert the status String → enum; default to ACTIVE if not specified
        ProductStatus statusEnum;
        try {
            statusEnum = (request.getStatus() != null)
                    ? ProductStatus.valueOf(request.getStatus().toUpperCase())
                    : ProductStatus.ACTIVE;
        } catch (IllegalArgumentException ex) {
            throw new com.ecommerce.common.exception.BusinessException(
                "INVALID_STATUS",
                "Invalid status value: '" + request.getStatus() +
                "'. Valid values: ACTIVE, INACTIVE, OUT_OF_STOCK, DISCONTINUED");
        }

        Page<Product> page = productRepository.findByFilters(
                request.getCategoryId(),
                statusEnum,
                request.getMinPrice(),
                request.getMaxPrice(),
                pageable);

        return ProductDTOs.PagedProductResponse.builder()
                .content(page.getContent().stream()
                             .map(this::toProductResponse)
                             .collect(Collectors.toList()))
                .page(page.getNumber())
                .size(page.getSize())
                .totalElements(page.getTotalElements())
                .totalPages(page.getTotalPages())
                .last(page.isLast())
                .build();
    }

    @Transactional(readOnly = true)
    public List<ProductDTOs.ProductResponse> getHotProducts() {
        return cacheManager.getHotProducts()
                .orElseGet(() -> {
                    List<Product> hotProducts = productRepository.findHotProducts(
                            PageRequest.of(0, 10));
                    List<ProductDTOs.ProductResponse> responses = hotProducts.stream()
                            .map(this::toProductResponse)
                            .collect(Collectors.toList());
                    cacheManager.putHotProducts(responses);
                    return responses;
                });
    }

    // =================== PRIVATE HELPERS ===================

    private Sort buildSort(String sortBy, String sortDir) {
        String field = (sortBy != null) ? switch (sortBy) {
            case "price" -> "price";
            case "name" -> "name";
            case "viewCount" -> "viewCount";
            default -> "createdAt";
        } : "createdAt";

        return "asc".equalsIgnoreCase(sortDir)
                ? Sort.by(field).ascending()
                : Sort.by(field).descending();
    }

    ProductDTOs.ProductResponse toProductResponse(Product product) {
        List<String> imageUrls = product.getImages() == null ? List.of() :
                product.getImages().stream()
                       .sorted(java.util.Comparator.comparingInt(
                           com.ecommerce.productservice.domain.ProductImage::getDisplayOrder))
                       .map(com.ecommerce.productservice.domain.ProductImage::getImageUrl)
                       .collect(Collectors.toList());

        ProductDTOs.CategoryInfo categoryInfo = product.getCategory() == null ? null :
                ProductDTOs.CategoryInfo.builder()
                        .categoryId(product.getCategory().getCategoryId())
                        .name(product.getCategory().getName())
                        .slug(product.getCategory().getSlug())
                        .build();

        return ProductDTOs.ProductResponse.builder()
                .productId(product.getProductId())
                .sku(product.getSku())
                .name(product.getName())
                .description(product.getDescription())
                .price(product.getPrice())
                .originalPrice(product.getOriginalPrice())
                .discountPercentage(product.getDiscountPercentage())
                .currency(product.getCurrency())
                .category(categoryInfo)
                .brand(product.getBrand())
                .status(product.getStatus().name())
                .featured(product.isFeatured())
                .viewCount(product.getViewCount())
                .imageUrls(imageUrls)
                .createdAt(product.getCreatedAt() != null ? product.getCreatedAt().toString() : null)
                .updatedAt(product.getUpdatedAt() != null ? product.getUpdatedAt().toString() : null)
                .build();
    }
}
