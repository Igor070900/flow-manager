package com.iedev.flowmanager.application.model;

import java.util.UUID;

/**
 * Представляет зарезервированное Outbox-событие, подготовленное к публикации.
 *
 * @param id идентификатор Outbox-события
 * @param aggregateId идентификатор связанной задачи конвертации
 * @param topic Kafka topic для публикации
 * @param payload содержимое события
 * @param lockToken токен текущей резервации
 * @param attempts количество предыдущих попыток публикации
 */
public record ReservedOutboxEvent(
        UUID id,
        UUID aggregateId,
        String topic,
        String payload,
        UUID lockToken,
        int attempts
) {
}