package com.iedev.flowmanager.adapter.in.web.dto;

import com.iedev.flowmanager.domain.model.ConversionStatus;

import java.time.Instant;
import java.util.UUID;

/**
 * Ответ с текущим статусом конвертации файла.
 */
public record ConversionTaskStatusResponse(
        UUID fileId,
        ConversionStatus status,
        Instant createdAt,
        Instant completedAt,
        ErrorResponse error
) {

    /**
     * Публичная информация об ошибке конвертации.
     *
     * @param code стабильный код ошибки
     * @param message понятное пользователю описание ошибки
     */
    public record ErrorResponse(
            String code,
            String message
    ) {}
}