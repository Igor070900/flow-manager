package com.iedev.flowmanager.application.event;

import java.util.UUID;

/**
 * Kafka event requesting file conversion.
 *
 * @param eventId unique event identifier
 * @param fileId conversion task identifier
 * @param bucket source object storage bucket
 * @param objectKey source object storage key
 * @param fileName original file name
 */
public record ConversionRequestEvent(
        UUID eventId,
        UUID fileId,
        String bucket,
        String objectKey,
        String fileName
) {
}