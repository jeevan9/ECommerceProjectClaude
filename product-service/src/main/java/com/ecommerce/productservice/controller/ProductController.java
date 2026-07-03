package com.ecommerce.productservice.controller;

import com.ecommerce.common.response.ApiResponse;
import com.ecommerce.productservice.dto.ProductDTOs;
import com.ecommerce.productservice.service.ProductService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.util.List;

/**
 * Product REST Controller.
 *
 * REST API Design:
 * GET  /products              → paginated product list (public)
 * GET  /products/{id}         → product detail (public)
 * GET  /products/hot          → featured/trending products (public, cached)
 * POST /products              → create product (ADMIN/SELLER only)
 * PUT  /products/{id}         → update product (ADMIN/SELLER only)
 * DELETE /products/{id}       → delete product (ADMIN only)
 */
@RestController
@RequestMapping("/products")
@RequiredArgsConstructor
@Tag(name = "Product Catalog", description = "Product browsing and management APIs")
public class ProductController {

    private final ProductService productService;

    @GetMapping("/hot")
    @Operation(summary = "Get hot/featured products (Redis cached)")
    public ResponseEntity<ApiResponse<List<ProductDTOs.ProductResponse>>> getHotProducts() {
        return ResponseEntity.ok(ApiResponse.success(productService.getHotProducts()));
    }

    @GetMapping("/{productId}")
    @Operation(summary = "Get product by ID (Cache Aside — Redis first, then DB)")
    public ResponseEntity<ApiResponse<ProductDTOs.ProductResponse>> getProduct(
            @PathVariable("productId") Long productId) {
        return ResponseEntity.ok(ApiResponse.success(productService.getProduct(productId)));
    }

    @GetMapping
    @Operation(summary = "Search/browse products with filters and pagination")
    public ResponseEntity<ApiResponse<ProductDTOs.PagedProductResponse>> searchProducts(
            @RequestParam(value = "categoryId", required = false) Long categoryId,
            @RequestParam(value = "minPrice", required = false) BigDecimal minPrice,
            @RequestParam(value = "maxPrice", required = false) BigDecimal maxPrice,
            @RequestParam(value = "brand", required = false) String brand,
            @RequestParam(value = "page", defaultValue = "0") int page,
            @RequestParam(value = "size", defaultValue = "20") int size,
            @RequestParam(value = "sortBy", defaultValue = "createdAt") String sortBy,
            @RequestParam(value = "sortDir", defaultValue = "desc") String sortDir) {

        ProductDTOs.ProductSearchRequest request = ProductDTOs.ProductSearchRequest.builder()
                .categoryId(categoryId)
                .minPrice(minPrice)
                .maxPrice(maxPrice)
                .brand(brand)
                .page(page)
                .size(size)
                .sortBy(sortBy)
                .sortDir(sortDir)
                .build();

        return ResponseEntity.ok(ApiResponse.success(productService.searchProducts(request)));
    }

    @PostMapping
    @PreAuthorize("hasAnyRole('ADMIN', 'SELLER')")
    @Operation(summary = "Create a new product (ADMIN/SELLER)")
    public ResponseEntity<ApiResponse<ProductDTOs.ProductResponse>> createProduct(
            @Valid @RequestBody ProductDTOs.CreateProductRequest request) {
        ProductDTOs.ProductResponse response = productService.createProduct(request);
        return ResponseEntity.status(HttpStatus.CREATED).body(
                ApiResponse.success(response, "Product created successfully"));
    }

    @PutMapping("/{productId}")
    @PreAuthorize("hasAnyRole('ADMIN', 'SELLER')")
    @Operation(summary = "Update product (invalidates Redis cache)")
    public ResponseEntity<ApiResponse<ProductDTOs.ProductResponse>> updateProduct(
            @PathVariable("productId") Long productId,
            @Valid @RequestBody ProductDTOs.UpdateProductRequest request) {
        return ResponseEntity.ok(ApiResponse.success(
                productService.updateProduct(productId, request), "Product updated"));
    }

    @DeleteMapping("/{productId}")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Delete product (ADMIN only)")
    public ResponseEntity<ApiResponse<Void>> deleteProduct(@PathVariable("productId") Long productId) {
        productService.deleteProduct(productId);
        return ResponseEntity.noContent().build();
    }
}
