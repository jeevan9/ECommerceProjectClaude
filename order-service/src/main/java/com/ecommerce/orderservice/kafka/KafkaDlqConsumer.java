package com.ecommerce.orderservice.kafka;

import com.ecommerce.common.event.BaseEvent;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.common.TopicPartition;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.listener.DeadLetterPublishingRecoverer;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.kafka.support.Acknowledgment;
import org.springframework.stereotype.Component;
import org.springframework.util.backoff.FixedBackOff;

/**
 * Dead Letter Queue Consumer — processes failed messages from DLQ topics.
 *
 * INTERVIEW TALKING POINT — DLQ Strategy:
 *
 * RETRY FLOW:
 * 1. Consumer throws exception processing message from "order-created"
 * 2. Spring Kafka retries 3 times with 1s backoff (DefaultErrorHandler + FixedBackOff)
 * 3. After 3 failures → message published to "order-created.DLQ" topic
 * 4. Alert/monitoring fires on DLQ message count > 0
 * 5. Developer investigates root cause
 * 6. Either: fix bug + replay DLQ, OR: manually discard after analysis
 *
 * RETRY TOPIC PATTERN (alternative to DLQ):
 * order-created → order-created.RETRY (delay 5 min) → order-created.RETRY-2 (delay 30 min)
 *   → order-created.DLQ (after all retries exhausted)
 *
 * INTERVIEW: When to use retry topics vs immediate DLQ?
 * - Transient failures (network, DB timeout): retry topics with backoff
 * - Permanent failures (invalid data, bug): DLQ immediately after fixed retries
 *
 * POISON MESSAGE:
 * A message that ALWAYS fails (e.g., corrupt data, schema mismatch)
 * Without DLQ: blocks the entire partition forever
 * With DLQ: skip and continue processing subsequent messages
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class KafkaDlqConsumer {

    private final KafkaTemplate<String, Object> kafkaTemplate;

    @KafkaListener(
        topics = {
            "order-created.DLQ",
            "inventory-reserved.DLQ",
            "payment-success.DLQ",
            "payment-failed.DLQ"
        },
        groupId = "dlq-monitoring-group"
    )
    public void processDlqMessage(ConsumerRecord<String, Object> record, Acknowledgment ack) {
        log.error("DLQ MESSAGE RECEIVED: topic={} partition={} offset={} key={}",
                record.topic(), record.partition(), record.offset(), record.key());

        // In production: alert via PagerDuty / Slack webhook
        // Alert: "DLQ has messages — immediate investigation required"

        // Log the message for analysis
        log.error("DLQ payload: {}", record.value());

        // Acknowledge — we've logged it, manual intervention required
        ack.acknowledge();
    }

    /**
     * DefaultErrorHandler for non-DLQ consumers:
     * Retry 3 times with 1s interval, then send to DLQ.
     *
     * This bean is used in KafkaConfig to configure the container factory.
     */
    public static DefaultErrorHandler createErrorHandler(KafkaTemplate<String, Object> kafkaTemplate) {
        // After 3 attempts with 1s interval → publish to .DLQ topic
        var recoverer = new DeadLetterPublishingRecoverer(kafkaTemplate,
                (record, ex) -> {
                    String dlqTopic = record.topic() + ".DLQ";
                    log.error("Sending message to DLQ: {} after {} attempts. Error: {}",
                            dlqTopic, 3, ex.getMessage());
                    return new TopicPartition(dlqTopic, -1); // -1 = let Kafka choose partition
                });

        // Retry 3 times, 1 second apart
        return new DefaultErrorHandler(recoverer, new FixedBackOff(1000L, 3));
    }
}
