package com.iedev.flowmanager.domain.model;

import java.util.Objects;

/**
 * Представляет информацию об ошибке, возникшей при конвертации задачи.
 *
 * @param code машинно-читаемый код ошибки
 * @param message описание ошибки для пользователя или вызывающей системы
 */
public record TaskError(
        String code,
        String message
) {
    public TaskError {
        Objects.requireNonNull(code, "code must not be null");
        Objects.requireNonNull(message, "message must not be null");

        if (code.isBlank()) {
            throw new IllegalArgumentException("code must not be null");
        }
        if (message.isBlank()) {
            throw new IllegalArgumentException("message must not be null");
        }
    }
}