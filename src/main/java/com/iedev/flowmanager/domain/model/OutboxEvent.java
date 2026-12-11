package com.iedev.flowmanager.domain.model;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * Event stored in the Outbox until it is published to the message broker.
 *
 * @param id unique event identifier
 * @param aggregateId identifier of the associated conversion task
 * @param eventType type of the event
 * @param topic destination Kafka topic
 * @param payload serialized event payload
 * @param createdAt event creation time
 * @param nextAttemptAt earliest time when the event can be published
 */
public record OutboxEvent(
        UUID id,
        UUID aggregateId,
        String eventType,
        String topic,
        String payload,
        Instant createdAt,
        Instant nextAttemptAt
) {
    public static final String CONVERSION_REQUESTED = "CONVERSION_REQUESTED";

    public OutboxEvent {
        Objects.requireNonNull(id, "id must not be null");
        Objects.requireNonNull(aggregateId, "aggregateId must not be null");
        Objects.requireNonNull(createdAt, "createdAt must not be null");
        Objects.requireNonNull(nextAttemptAt, "nextAttemptAt must not be null");

        if (eventType == null || eventType.isBlank()) {
            throw new IllegalArgumentException("eventType must not be blank");
        }
        if (topic == null || topic.isBlank()) {
            throw new IllegalArgumentException("topic must not be blank");
        }
        if (payload == null || payload.isBlank()) {
            throw new IllegalArgumentException("payload must not be blank");
        }
    }
}