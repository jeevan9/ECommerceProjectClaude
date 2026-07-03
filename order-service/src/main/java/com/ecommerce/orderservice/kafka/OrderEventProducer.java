package com.ecommerce.orderservice.kafka;

import com.ecommerce.common.event.OrderCreatedEvent;
import io.micrometer.core.instrument.MeterRegistry;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.support.SendResult;
import org.springframework.stereotype.Component;

import java.util.concurrent.CompletableFuture;

/**
 * OrderEventProducer — publishes OrderCreatedEvent to Kafka.
 *
 * INTERVIEW TALKING POINT — Kafka Producer Design:
 *
 * 1. PARTITION KEY = orderId
 *    - All events for the same order go to the SAME partition
 *    - Partition ordering is guaranteed → Inventory sees OrderCreated before PaymentFailed
 *    - Without key: events distributed round-robin → ORDER NOT GUARANTEED
 *
 * 2. ASYNC vs SYNC publishing:
 *    - Async (our approach): send() returns CompletableFuture, non-blocking
 *    - Sync: get() blocks until broker acknowledges — higher latency, lower throughput
 *    - We use async with callback for error logging
 *
 * 3. WHAT IF Kafka is DOWN when publishing?
 *    - Option A (our approach): Spring Kafka auto-retries (retries=3) with backoff
 *    - Option B: Transactional Outbox Pattern — write event to DB table in same TX,
 *      separate poller reads and publishes to Kafka
 *    - Outbox Pattern prevents: "order saved to DB but event never published" scenario
 *    - INTERVIEW: For exactly-once semantics end-to-end, use Transactional Outbox
 *
 * 4. IDEMPOTENT PRODUCER (enable.idempotence=true):
 *    - Producer assigns sequence numbers to messages
 *    - Broker deduplicates retried messages with same sequence number
 *    - Guarantees exactly-once at producer → broker level
 *
 * 5. acks=all: leader + ALL in-sync replicas acknowledge before success
 *    - Prevents data loss if leader fails before replication
 *    - Higher latency vs acks=1 (leader only)
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class OrderEventProducer {

    private static final String ORDER_CREATED_TOPIC = "order-created";

    private final KafkaTemplate<String, Object> kafkaTemplate;
    private final MeterRegistry meterRegistry;

    @Value("${spring.kafka.bootstrap-servers}")
    private String bootstrapServers;

    /**
     * Publishes OrderCreatedEvent with orderId as partition key.
     * Async with callback for observability.
     */
    public void publishOrderCreated(OrderCreatedEvent event) {
        log.info("Publishing OrderCreatedEvent for orderId={} to topic={}",
                event.getOrderId(), ORDER_CREATED_TOPIC);

        CompletableFuture<SendResult<String, Object>> future =
                kafkaTemplate.send(ORDER_CREATED_TOPIC, event.getOrderId(), event);

        future.whenComplete((result, ex) -> {
            if (ex != null) {
                log.error("Failed to publish OrderCreatedEvent for orderId={}: {}",
                        event.getOrderId(), ex.getMessage(), ex);
                meterRegistry.counter("kafka.publish.error",
                        "topic", ORDER_CREATED_TOPIC,
                        "event", "OrderCreated").increment();
            } else {
                log.info("OrderCreatedEvent published successfully: orderId={} " +
                         "partition={} offset={}",
                        event.getOrderId(),
                        result.getRecordMetadata().partition(),
                        result.getRecordMetadata().offset());
                meterRegistry.counter("kafka.publish.success",
                        "topic", ORDER_CREATED_TOPIC,
                        "event", "OrderCreated").increment();
            }
        });
    }
}
