package com.iedev.flowmanager.application.event;

import java.time.Instant;
import java.util.UUID;

/**
 * Событие с результатом конвертации, полученное из PDF Toolkit.
 *
 * @param eventId уникальный идентификатор события
 * @param correlationId идентификатор исходного события запроса
 * @param fileId идентификатор задачи конвертации
 * @param status итоговый статус конвертации
 * @param result ссылка на результат конвертации
 * @param error информация об ошибке конвертации
 * @param completedAt время завершения конвертации
 */
public record ConversionResultEvent(
        UUID eventId,
        UUID correlationId,
        UUID fileId,
        String status,
        ResultObject result,
        ErrorDetails error,
        Instant completedAt
) {

    /**
     * Представляет ссылку на созданный файл.
     *
     * @param bucket имя бакета
     * @param objectKey ключ объекта в бакете
     * @param fileName имя файла
     */
    public record ResultObject(
            String bucket,
            String objectKey,
            String fileName
    ) {
    }

    /**
     * Представляет информацию об ошибке конвертации.
     *
     * @param code код ошибки
     * @param message описание ошибки
     */
    public record ErrorDetails(
            String code,
            String message
    ) {
    }
}