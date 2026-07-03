package com.ecommerce.orderservice.service;

import com.ecommerce.common.event.OrderCreatedEvent;
import com.ecommerce.common.exception.BusinessException;
import com.ecommerce.common.exception.ResourceNotFoundException;
import com.ecommerce.orderservice.domain.Order;
import com.ecommerce.orderservice.domain.OrderItem;
import com.ecommerce.orderservice.dto.OrderDTOs;
import com.ecommerce.orderservice.kafka.OrderEventProducer;
import com.ecommerce.orderservice.repository.OrderRepository;
import io.github.resilience4j.ratelimiter.annotation.RateLimiter;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * OrderService — the core business logic service.
 *
 * INTERVIEW TALKING POINT — @RateLimiter:
 * - Prevents system overload during traffic spikes (flash sales, bot attacks)
 * - Token Bucket algorithm: bucket refills at fixed rate
 * - If bucket empty (rate exceeded): request fails with RateLimitException
 * - Alternative: Leaky Bucket (smoother output, discards excess requests)
 * - In production: use Redis-based distributed rate limiter for multi-instance rate limiting
 *   (Resilience4j rate limiter is per-JVM, not distributed)
 *
 * INTERVIEW TALKING POINT — Transaction Design:
 * - createOrder() is @Transactional: DB save + Kafka publish
 * - PROBLEM: Kafka is NOT in the same transaction as DB
 * - If DB commits but Kafka publish fails → orphaned order (no inventory check)
 * - SOLUTION: Transactional Outbox Pattern
 *   1. Save order + save event to OUTBOX table in same DB transaction
 *   2. Background job (Debezium CDC or scheduled poller) reads OUTBOX and publishes to Kafka
 *   3. Atomicity guaranteed by single DB transaction
 *
 * For this interview project: we use simple async publish with retry
 * (acknowledging the trade-off vs Outbox pattern)
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class OrderService {

    private final OrderRepository orderRepository;
    private final OrderEventProducer eventProducer;

    @Transactional
    @RateLimiter(name = "order-creation", fallbackMethod = "orderCreationRateLimitFallback")
    public OrderDTOs.OrderResponse createOrder(Long userId, OrderDTOs.CreateOrderRequest request) {
        log.info("Creating order for userId={} with {} items", userId, request.getItems().size());

        // 1. Calculate amounts
        BigDecimal subtotal = request.getItems().stream()
                .map(item -> item.getUnitPrice().multiply(BigDecimal.valueOf(item.getQuantity())))
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        BigDecimal taxAmount = subtotal.multiply(BigDecimal.valueOf(0.08)); // 8% tax
        BigDecimal shippingAmount = subtotal.compareTo(BigDecimal.valueOf(50)) >= 0
                ? BigDecimal.ZERO
                : BigDecimal.valueOf(9.99); // Free shipping above $50

        BigDecimal totalAmount = subtotal.add(taxAmount).add(shippingAmount);

        // 2. Build Order entity
        String orderId = UUID.randomUUID().toString();
        Order order = Order.builder()
                .orderId(orderId)
                .userId(userId)
                .status(Order.OrderStatus.PENDING)
                .subtotal(subtotal)
                .taxAmount(taxAmount)
                .shippingAmount(shippingAmount)
                .totalAmount(totalAmount)
                .shippingStreet(request.getShippingAddress().getStreet())
                .shippingCity(request.getShippingAddress().getCity())
                .shippingState(request.getShippingAddress().getState())
                .shippingCountry(request.getShippingAddress().getCountry())
                .shippingZip(request.getShippingAddress().getZipCode())
                .build();

        // 3. Add items
        request.getItems().forEach(itemReq -> {
            OrderItem item = OrderItem.builder()
                    .productId(itemReq.getProductId())
                    .productName(itemReq.getProductName())
                    .sku(itemReq.getSku())
                    .quantity(itemReq.getQuantity())
                    .unitPrice(itemReq.getUnitPrice())
                    .subtotal(itemReq.getUnitPrice().multiply(BigDecimal.valueOf(itemReq.getQuantity())))
                    .build();
            order.addItem(item);
        });

        Order savedOrder = orderRepository.save(order);
        log.info("Order saved: orderId={} totalAmount={}", orderId, totalAmount);

        // 4. Publish OrderCreated event to Kafka → triggers Inventory Service
        OrderCreatedEvent event = buildOrderCreatedEvent(savedOrder);
        eventProducer.publishOrderCreated(event);

        return toOrderResponse(savedOrder);
    }

    @Transactional(readOnly = true)
    public OrderDTOs.OrderResponse getOrder(String orderId, Long userId) {
        Order order = orderRepository.findByOrderIdAndUserId(orderId, userId)
                .orElseThrow(() -> new ResourceNotFoundException("Order", orderId));
        return toOrderResponse(order);
    }

    @Transactional(readOnly = true)
    public List<OrderDTOs.OrderResponse> getUserOrders(Long userId) {
        return orderRepository.findByUserIdOrderByCreatedAtDesc(userId)
                .stream()
                .map(this::toOrderResponse)
                .collect(Collectors.toList());
    }

    @Transactional
    public void cancelOrder(String orderId, Long userId, String reason) {
        Order order = orderRepository.findByOrderIdAndUserId(orderId, userId)
                .orElseThrow(() -> new ResourceNotFoundException("Order", orderId));

        if (!order.canTransitionTo(Order.OrderStatus.CANCELLED)) {
            throw new BusinessException("CANNOT_CANCEL_ORDER",
                "Order cannot be cancelled in status: " + order.getStatus().name());
        }

        order.transitionTo(Order.OrderStatus.CANCELLED, reason);
        order.setCancellationReason(reason);
        orderRepository.save(order);
        log.info("Order {} cancelled by userId={}", orderId, userId);
    }

    // Rate limiter fallback
    public OrderDTOs.OrderResponse orderCreationRateLimitFallback(
            Long userId, OrderDTOs.CreateOrderRequest request, Throwable t) {
        log.warn("Rate limit exceeded for order creation userId={}: {}", userId, t.getMessage());
        throw new BusinessException("RATE_LIMIT_EXCEEDED",
            "Too many order requests. Please try again in a moment.");
    }

    // =================== HELPERS ===================

    private OrderCreatedEvent buildOrderCreatedEvent(Order order) {
        List<OrderCreatedEvent.OrderItem> eventItems = order.getItems().stream()
                .map(item -> new OrderCreatedEvent.OrderItem(
                        String.valueOf(item.getProductId()),
                        item.getProductName(),
                        item.getQuantity(),
                        item.getUnitPrice(),
                        item.getSubtotal()))
                .collect(Collectors.toList());

        return OrderCreatedEvent.builder()
                .eventId(UUID.randomUUID().toString())
                .correlationId(UUID.randomUUID().toString())
                .occurredAt(Instant.now())
                .sourceService("order-service")
                .orderId(order.getOrderId())
                .userId(String.valueOf(order.getUserId()))
                .items(eventItems)
                .totalAmount(order.getTotalAmount())
                .currency(order.getCurrency())
                .shippingAddress(new OrderCreatedEvent.ShippingAddress(
                        order.getShippingStreet(), order.getShippingCity(),
                        order.getShippingState(), order.getShippingCountry(),
                        order.getShippingZip()))
                .orderPlacedAt(order.getCreatedAt())
                .build();
    }

    private OrderDTOs.OrderResponse toOrderResponse(Order order) {
        List<OrderDTOs.OrderItemResponse> items = order.getItems().stream()
                .map(item -> OrderDTOs.OrderItemResponse.builder()
                        .itemId(item.getItemId())
                        .productId(item.getProductId())
                        .productName(item.getProductName())
                        .sku(item.getSku())
                        .quantity(item.getQuantity())
                        .unitPrice(item.getUnitPrice())
                        .subtotal(item.getSubtotal())
                        .build())
                .collect(Collectors.toList());

        return OrderDTOs.OrderResponse.builder()
                .orderId(order.getOrderId())
                .userId(order.getUserId())
                .status(order.getStatus().name())
                .subtotal(order.getSubtotal())
                .taxAmount(order.getTaxAmount())
                .shippingAmount(order.getShippingAmount())
                .totalAmount(order.getTotalAmount())
                .currency(order.getCurrency())
                .paymentId(order.getPaymentId())
                .items(items)
                .createdAt(order.getCreatedAt() != null ? order.getCreatedAt().toString() : null)
                .updatedAt(order.getUpdatedAt() != null ? order.getUpdatedAt().toString() : null)
                .build();
    }
}
