package com.iedev.flowmanager.application.event;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Событие с результатом конвертации файла.
 *
 * @param eventId идентификатор события результата
 * @param correlationId идентификатор исходного запроса конвертации
 * @param status итоговый статус конвертации
 * @param result итоговый объект в S3
 * @param skippedFiles список файлов, пропущенных при обработке ZIP
 * @param error информация об ошибке конвертации
 * @param completedAt время завершения конвертации
 */
public record ConversionResultEvent(
        UUID eventId,
        UUID correlationId,
        String status,
        ResultObject result,
        List<SkippedFile> skippedFiles,
        ErrorDetails error,
        Instant completedAt
) {

    public ConversionResultEvent {
        skippedFiles = skippedFiles == null
                ? List.of()
                : List.copyOf(skippedFiles);
    }

    public record ResultObject(
            String bucket,
            String objectKey,
            String fileName
    ) {}

    public record SkippedFile(
            String fileName,
            String reason
    ) {}

    public record ErrorDetails(
            String code,
            String message
    ) {}
}