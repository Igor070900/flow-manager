package com.iedev.flowmanager.adapter.in.web.dto;

import com.iedev.flowmanager.domain.model.ConversionStatus;
import com.iedev.flowmanager.domain.model.TaskError;

import java.time.Instant;
import java.util.UUID;

/**
 * Ответ REST API с текущим статусом задачи конвертации.
 *
 * @param fileId идентификатор файла
 * @param status текущий статус конвертации
 * @param createdAt время создания задачи
 * @param completedAt время завершения конвертации
 * @param error информация об ошибке, если конвертация завершилась неудачно
 */
public record ConversionTaskStatusResponse(
        UUID fileId,
        ConversionStatus status,
        Instant createdAt,
        Instant completedAt,
        TaskError error
) {
}