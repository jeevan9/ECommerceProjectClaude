package com.ecommerce.cartservice.service;

import com.ecommerce.common.exception.BusinessException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.HashMap;
import java.util.Map;

/**
 * CartService — shopping cart backed by Redis.
 *
 * INTERVIEW TALKING POINT — Cart Storage Architecture:
 *
 * ACTIVE CART → Redis (Hash data structure)
 * - key: "cart:{userId}"
 * - field: productId
 * - value: JSON {quantity, price, name, sku}
 * - TTL: 24 hours (refreshed on every cart operation)
 *
 * SAVED CART ("Save for later") → Oracle DB
 * - Persisted indefinitely
 * - Restored when user logs back in
 *
 * WHY Redis for active cart?
 * - Sub-millisecond HSET/HGET for cart operations
 * - Natural TTL for cart expiry (abandoned carts)
 * - Hash data structure: O(1) add/remove/update per item
 * - Atomic HSET/HINCRBY: safe for concurrent updates (two tabs open)
 *
 * WHY not DB for active cart?
 * - Cart is frequently modified (add, remove, update qty)
 * - DB INSERT/UPDATE/DELETE per cart operation = 3-10x more latency
 * - DB transaction per item add = unnecessary overhead
 *
 * INTERVIEW: What if Redis loses cart data (crash/restart)?
 * - Redis RDB persistence: snapshots to disk (our config: save 60 1)
 * - Redis AOF: append-only log (stronger durability but more disk I/O)
 * - For cart: acceptable to lose last 60s of cart changes (minor UX issue)
 * - Critical data (orders, payments): always in Oracle
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class CartService {

    private final RedisTemplate<String, Object> redisTemplate;
    private final ObjectMapper objectMapper;

    @Value("${cart.ttl-hours:24}")
    private long cartTtlHours;

    private static final int MAX_CART_ITEMS = 50;

    private String cartKey(Long userId) {
        return "cart:" + userId;
    }

    public Map<String, Object> getCart(Long userId) {
        String key = cartKey(userId);
        Map<Object, Object> cartData = redisTemplate.opsForHash().entries(key);
        Map<String, Object> result = new HashMap<>();

        BigDecimal total = BigDecimal.ZERO;
        int totalItems = 0;

        for (Map.Entry<Object, Object> entry : cartData.entrySet()) {
            CartItem item = convertToCartItem(entry.getValue());
            result.put(entry.getKey().toString(), item);
            total = total.add(item.unitPrice()
                    .multiply(BigDecimal.valueOf(item.quantity())));
            totalItems += item.quantity();
        }

        result.put("__total", total);
        result.put("__itemCount", totalItems);
        return result;
    }

    public void addItem(Long userId, String productId, String productName,
                         String sku, int quantity, BigDecimal unitPrice) {
        String key = cartKey(userId);

        // Check max items limit
        long currentSize = redisTemplate.opsForHash().size(key);
        if (currentSize >= MAX_CART_ITEMS && !redisTemplate.opsForHash().hasKey(key, productId)) {
            throw new BusinessException("CART_FULL",
                "Cart cannot exceed " + MAX_CART_ITEMS + " unique items");
        }

        // Check if item already exists — update quantity
        Object existing = redisTemplate.opsForHash().get(key, productId);
        if (existing != null) {
            CartItem existingItem = convertToCartItem(existing);
            quantity += existingItem.quantity();
        }

        CartItem item = new CartItem(productId, productName, sku, quantity, unitPrice);
        redisTemplate.opsForHash().put(key, productId, item);

        // Refresh TTL on every cart operation
        redisTemplate.expire(key, Duration.ofHours(cartTtlHours));

        log.debug("Added to cart: userId={} productId={} qty={}", userId, productId, quantity);
    }

    public void removeItem(Long userId, String productId) {
        String key = cartKey(userId);
        redisTemplate.opsForHash().delete(key, productId);
        redisTemplate.expire(key, Duration.ofHours(cartTtlHours));
        log.debug("Removed from cart: userId={} productId={}", userId, productId);
    }

    public void updateQuantity(Long userId, String productId, int quantity) {
        if (quantity <= 0) {
            removeItem(userId, productId);
            return;
        }

        String key = cartKey(userId);
        Object existing = redisTemplate.opsForHash().get(key, productId);
        if (existing == null) {
            throw new BusinessException("ITEM_NOT_IN_CART",
                "Product " + productId + " is not in cart");
        }

        CartItem item = convertToCartItem(existing);
        item = new CartItem(item.productId(), item.productName(), item.sku(),
                quantity, item.unitPrice());
        redisTemplate.opsForHash().put(key, productId, item);
        redisTemplate.expire(key, Duration.ofHours(cartTtlHours));
    }

    public void clearCart(Long userId) {
        redisTemplate.delete(cartKey(userId));
        log.info("Cart cleared for userId={}", userId);
    }

    private CartItem convertToCartItem(Object obj) {
        if (obj instanceof CartItem ci) return ci;
        if (obj instanceof Map) {
            try {
                return objectMapper.convertValue(obj, CartItem.class);
            } catch (Exception e) {
                log.error("Failed to convert Map to CartItem", e);
            }
        }
        // Jackson deserialization from Redis
        throw new IllegalArgumentException("Cannot convert cart item: " + obj.getClass());
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class CartItem {
        private String productId;
        private String productName;
        private String sku;
        private int quantity;
        private BigDecimal unitPrice;

        // Bridge methods to maintain record-style compatibility with existing code
        public String productId() { return productId; }
        public String productName() { return productName; }
        public String sku() { return sku; }
        public int quantity() { return quantity; }
        public BigDecimal unitPrice() { return unitPrice; }
    }
}
