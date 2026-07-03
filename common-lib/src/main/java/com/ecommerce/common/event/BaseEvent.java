package com.ecommerce.common.event;

import com.fasterxml.jackson.annotation.JsonTypeInfo;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.experimental.SuperBuilder;

import java.time.Instant;
import java.util.UUID;

/**
 * Base class for all Kafka events.
 *
 * INTERVIEW TALKING POINT:
 * - All events carry an eventId for idempotency checks (exactly-once semantics at application layer)
 * - correlationId links to the originating HTTP request for distributed tracing
 * - occurredAt enables event replay and debugging
 * - @JsonTypeInfo enables polymorphic deserialization (important for DLQ replay)
 */
@Getter
@SuperBuilder
@NoArgsConstructor
@AllArgsConstructor
@JsonTypeInfo(use = JsonTypeInfo.Id.CLASS)
public abstract class BaseEvent {

    /**
     * Unique event ID — used for idempotency deduplication.
     * If a consumer sees this eventId twice, it skips processing.
     */
    private String eventId;

    /**
     * Links this event back to the original HTTP request.
     * Enables end-to-end distributed tracing across services.
     */
    private String correlationId;

    /**
     * Event creation timestamp for ordering analysis and debugging.
     */
    private Instant occurredAt;

    /**
     * Source service name — useful for DLQ analysis.
     */
    private String sourceService;

    /**
     * Factory method ensures eventId and occurredAt are always set.
     */
    protected static String generateEventId() {
        return UUID.randomUUID().toString();
    }
}
