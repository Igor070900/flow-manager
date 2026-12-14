package com.iedev.flowmanager.domain.model;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * Событие, полученное и зарегистрированное в Inbox.
 *
 * @param eventId          уникальный идентификатор события
 * @param correlationId    идентификатор соответствующего запроса
 * @param payload          исходное содержимое события
 * @param processingStatus статус обработки события
 * @param receivedAt       время получения события
 */
public record InboxEvent(
        UUID eventId,
        UUID correlationId,
        String payload,
        InboxProcessingStatus processingStatus,
        Instant receivedAt
) {
    public InboxEvent {
        Objects.requireNonNull(eventId, "eventId must not be null");
        Objects.requireNonNull(correlationId, "correlationId must not be null");
        Objects.requireNonNull(payload, "payload must not be null");
        Objects.requireNonNull(processingStatus, "processingStatus must not be null");
        Objects.requireNonNull(receivedAt, "receivedAt must not be null");
    }
}