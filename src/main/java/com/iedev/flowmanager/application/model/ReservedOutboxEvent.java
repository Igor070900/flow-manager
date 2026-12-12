package com.iedev.flowmanager.application.model;

import java.util.UUID;

/**
 * An Outbox event reserved for publication to Kafka.
 *
 * @param id        the Outbox event identifier
 * @param topic     the Kafka topic
 * @param payload   the JSON event payload
 * @param lockToken the current lock token
 */
public record ReservedOutboxEvent(
        UUID id,
        String topic,
        String payload,
        UUID lockToken,
        int attempts
) {
}