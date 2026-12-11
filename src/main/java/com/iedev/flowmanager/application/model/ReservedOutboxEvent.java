package com.iedev.flowmanager.application.model;

import java.util.UUID;

/**
 * Outbox-событие, зарезервированное для публикации в Kafka.
 *
 * @param id идентификатор Outbox-события
 * @param topic Kafka-топик
 * @param payload JSON-содержимое события
 * @param lockToken токен текущей блокировки
 */
public record ReservedOutboxEvent(
        UUID id,
        String topic,
        String payload,
        UUID lockToken,
        int attempts
) {
}