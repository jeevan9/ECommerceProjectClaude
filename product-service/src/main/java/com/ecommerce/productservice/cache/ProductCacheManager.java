package com.ecommerce.productservice.cache;

import com.ecommerce.productservice.dto.ProductDTOs;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.List;
import java.util.Optional;

/**
 * ProductCacheManager — implements Cache Aside Pattern for product data.
 *
 * INTERVIEW TALKING POINT — Cache Aside Pattern:
 *
 * FLOW (Read):
 * 1. Application checks Redis cache first
 * 2. CACHE HIT → return cached value immediately (no DB call)
 * 3. CACHE MISS → query Oracle DB, store result in Redis, return data
 *
 * FLOW (Write/Update):
 * 1. Update Oracle DB
 * 2. Invalidate (delete) Redis cache entry
 * 3. Next read will populate fresh data from DB
 *
 * WHY Cache Aside (vs Write Through)?
 * - Cache Aside: App explicitly manages cache — more control
 * - Write Through: Every write goes to cache AND DB — cache always consistent but extra write latency
 * - Write Back: Write to cache only, flush to DB async — RISK: data loss on cache failure
 * - Cache Aside preferred when reads >> writes (product catalog is read-heavy)
 *
 * CACHE KEY DESIGN:
 * - product:detail:{productId} → single product response
 * - product:list:cat:{categoryId}:page:{page} → paginated product list by category
 * - product:hot → top 10 hot/featured products (refreshed every 30 min)
 *
 * TTL STRATEGY:
 * - product detail: 10 min (allows minor staleness for high read volume)
 * - product list: 5 min (list queries are expensive — worth caching even briefly)
 * - hot products: 30 min (trending data updates slowly)
 *
 * CACHE INVALIDATION PROBLEM (mentioned in interviews):
 * "There are only two hard things in CS: cache invalidation and naming things"
 * - Strategy: invalidate on product UPDATE/DELETE, not on read
 * - For high-frequency updates: use short TTL and accept eventual consistency
 * - For critical data (price): bypass cache or use very short TTL (30s)
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ProductCacheManager {

    private final RedisTemplate<String, Object> redisTemplate;
    private final ObjectMapper objectMapper;

    @Value("${cache.ttl.product-detail:600}")
    private long productDetailTtlSeconds;

    @Value("${cache.ttl.product-list:300}")
    private long productListTtlSeconds;

    @Value("${cache.ttl.hot-products:1800}")
    private long hotProductsTtlSeconds;

    // =================== KEY BUILDERS ===================

    public static String productDetailKey(Long productId) {
        return "product:detail:" + productId;
    }

    public static String productListKey(Long categoryId, int page, int size) {
        return "product:list:cat:" + categoryId + ":page:" + page + ":size:" + size;
    }

    public static String hotProductsKey() {
        return "product:hot";
    }

    // =================== PRODUCT DETAIL CACHE ===================

    public Optional<ProductDTOs.ProductResponse> getProductDetail(Long productId) {
        String key = productDetailKey(productId);
        try {
            Object cached = redisTemplate.opsForValue().get(key);
            if (cached != null) {
                log.debug("Cache HIT: {}", key);
                ProductDTOs.ProductResponse response =
                    objectMapper.convertValue(cached, ProductDTOs.ProductResponse.class);
                return Optional.of(response);
            }
            log.debug("Cache MISS: {}", key);
        } catch (Exception ex) {
            // INTERVIEW POINT: Fail open — if Redis is down, fall through to DB
            // Never let cache failure break the application (graceful degradation)
            log.warn("Redis error on cache GET for key: {} — falling back to DB", key, ex);
        }
        return Optional.empty();
    }

    public void putProductDetail(Long productId, ProductDTOs.ProductResponse response) {
        String key = productDetailKey(productId);
        try {
            redisTemplate.opsForValue().set(key, response, Duration.ofSeconds(productDetailTtlSeconds));
            log.debug("Cached product detail: {} TTL={}s", key, productDetailTtlSeconds);
        } catch (Exception ex) {
            log.warn("Redis error on cache PUT for key: {}", key, ex);
        }
    }

    public void evictProductDetail(Long productId) {
        String key = productDetailKey(productId);
        try {
            Boolean deleted = redisTemplate.delete(key);
            log.info("Cache evicted: {} deleted={}", key, deleted);
        } catch (Exception ex) {
            log.warn("Redis error on cache EVICT for key: {}", key, ex);
        }
    }

    // =================== HOT PRODUCTS CACHE ===================

    public Optional<List<ProductDTOs.ProductResponse>> getHotProducts() {
        String key = hotProductsKey();
        try {
            Object cached = redisTemplate.opsForValue().get(key);
            if (cached != null) {
                log.debug("Cache HIT: hot-products");
                List<ProductDTOs.ProductResponse> list = objectMapper.convertValue(
                    cached,
                    objectMapper.getTypeFactory().constructCollectionType(
                        List.class, ProductDTOs.ProductResponse.class));
                return Optional.of(list);
            }
        } catch (Exception ex) {
            log.warn("Redis error on hot products GET", ex);
        }
        return Optional.empty();
    }

    public void putHotProducts(List<ProductDTOs.ProductResponse> products) {
        String key = hotProductsKey();
        try {
            redisTemplate.opsForValue().set(key, products, Duration.ofSeconds(hotProductsTtlSeconds));
            log.debug("Cached {} hot products TTL={}s", products.size(), hotProductsTtlSeconds);
        } catch (Exception ex) {
            log.warn("Redis error on hot products PUT", ex);
        }
    }

    public void evictAllProductCaches() {
        try {
            // Pattern-based deletion — use with caution in production (SCAN vs KEYS)
            // INTERVIEW: Never use KEYS * in production — it blocks Redis
            // Use SCAN iterator instead
            var keys = redisTemplate.keys("product:*");
            if (keys != null && !keys.isEmpty()) {
                redisTemplate.delete(keys);
                log.info("Evicted {} product cache entries", keys.size());
            }
        } catch (Exception ex) {
            log.warn("Redis error on bulk cache eviction", ex);
        }
    }
}
