package com.ecommerce.cartservice.controller;

import com.ecommerce.cartservice.service.CartService;
import com.ecommerce.common.response.ApiResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.util.Map;

/**
 * Cart REST Controller.
 */
@RestController
@RequestMapping("/cart")
@RequiredArgsConstructor
@Tag(name = "Shopping Cart", description = "Cart management APIs backed by Redis")
public class CartController {

    private final CartService cartService;

    @GetMapping
    @PreAuthorize("isAuthenticated()")
    @Operation(summary = "Retrieve current user's shopping cart")
    public ResponseEntity<ApiResponse<Map<String, Object>>> getCart(HttpServletRequest httpRequest) {
        Long userId = (Long) httpRequest.getAttribute("userId");
        return ResponseEntity.ok(ApiResponse.success(cartService.getCart(userId)));
    }

    @PostMapping("/items")
    @PreAuthorize("isAuthenticated()")
    @Operation(summary = "Add an item to the shopping cart")
    public ResponseEntity<ApiResponse<Void>> addItem(
            @Valid @RequestBody AddItemRequest request,
            HttpServletRequest httpRequest) {
        Long userId = (Long) httpRequest.getAttribute("userId");
        cartService.addItem(
                userId,
                request.productId(),
                request.productName(),
                request.sku(),
                request.quantity(),
                request.unitPrice()
        );
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.success(null, "Item added to cart successfully"));
    }

    @PutMapping("/items/{productId}")
    @PreAuthorize("isAuthenticated()")
    @Operation(summary = "Update quantity of a specific item in the cart")
    public ResponseEntity<ApiResponse<Void>> updateQuantity(
            @PathVariable String productId,
            @RequestParam("quantity") int quantity,
            HttpServletRequest httpRequest) {
        Long userId = (Long) httpRequest.getAttribute("userId");
        cartService.updateQuantity(userId, productId, quantity);
        return ResponseEntity.ok(ApiResponse.success(null, "Cart item quantity updated successfully"));
    }

    @DeleteMapping("/items/{productId}")
    @PreAuthorize("isAuthenticated()")
    @Operation(summary = "Remove an item from the shopping cart")
    public ResponseEntity<ApiResponse<Void>> removeItem(
            @PathVariable String productId,
            HttpServletRequest httpRequest) {
        Long userId = (Long) httpRequest.getAttribute("userId");
        cartService.removeItem(userId, productId);
        return ResponseEntity.ok(ApiResponse.success(null, "Item removed from cart successfully"));
    }

    @DeleteMapping
    @PreAuthorize("isAuthenticated()")
    @Operation(summary = "Clear the entire shopping cart")
    public ResponseEntity<ApiResponse<Void>> clearCart(HttpServletRequest httpRequest) {
        Long userId = (Long) httpRequest.getAttribute("userId");
        cartService.clearCart(userId);
        return ResponseEntity.ok(ApiResponse.success(null, "Cart cleared successfully"));
    }

    public record AddItemRequest(
            @NotBlank(message = "Product ID is required") String productId,
            @NotBlank(message = "Product name is required") String productName,
            String sku,
            @Min(value = 1, message = "Quantity must be at least 1") int quantity,
            @NotNull(message = "Unit price is required") BigDecimal unitPrice
    ) {}
}
