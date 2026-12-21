package com.iedev.flowmanager.application.event;

import java.util.UUID;

/**
 * Событие запроса на конвертацию файла, публикуемое в Kafka.
 *
 * @param eventId   уникальный идентификатор события для корреляции результата
 * @param bucket    S3 bucket исходного файла
 * @param objectKey ключ исходного объекта в S3
 * @param fileName  исходное имя файла
 */
public record ConversionRequestEvent(
        UUID eventId,
        String bucket,
        String objectKey,
        String fileName
) {
}