package com.iedev.flowmanager.application.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.iedev.flowmanager.application.event.ConversionRequestEvent;
import com.iedev.flowmanager.application.port.in.UploadFileCommand;
import com.iedev.flowmanager.application.port.in.UploadFileUseCase;
import com.iedev.flowmanager.application.port.out.ConversionTaskRepositoryPort;
import com.iedev.flowmanager.application.port.out.ObjectStoragePort;
import com.iedev.flowmanager.config.ConversionProperties;
import com.iedev.flowmanager.config.StorageProperties;
import com.iedev.flowmanager.domain.exception.InvalidFileException;
import com.iedev.flowmanager.domain.model.ConversionTask;
import com.iedev.flowmanager.domain.model.OutboxEvent;
import com.iedev.flowmanager.domain.model.StorageObjectReference;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * Application service responsible for uploading files and creating conversion tasks.
 *
 * <p>Stores the source file in object storage and persists the corresponding
 * conversion task in the database.</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class UploadFileService implements UploadFileUseCase {

    private final ObjectStoragePort objectStoragePort;
    private final PersistConversionTaskService persistConversionTaskService;
    private final StorageProperties storageProperties;
    private final ConversionProperties conversionProperties;
    private final ObjectMapper objectMapper;

    /**
     * Uploads a file and creates a conversion task.
     *
     * @param command upload parameters
     * @return identifier of the created conversion task
     * @throws InvalidFileException if the uploaded file is empty or its size is invalid
     * @throws IllegalStateException if file upload or task persistence fails
     */
    @Override
    public UUID upload(UploadFileCommand command) {
        Objects.requireNonNull(command, "command must not be null");

        UUID fileId = UUID.randomUUID();
        String bucket = storageProperties.uploadBucket();
        String objectKey = "source/" + fileId;

        Path tempFile = null;
        boolean uploaded = false;

        try {
            tempFile = Files.createTempFile("flow-manager-", ".tmp");
            Files.copy(
                    command.inputStream(),
                    tempFile,
                    StandardCopyOption.REPLACE_EXISTING
            );

            long actualFileSize = Files.size(tempFile);
            if (actualFileSize != command.fileSize()) {
                throw new InvalidFileException("Uploaded file size does not match the declared size");
            }
            if (actualFileSize == 0) {
                throw new InvalidFileException("File must not be empty");
            }

            objectStoragePort.upload(bucket, objectKey, tempFile);
            uploaded = true;

            var sourceObject = new StorageObjectReference(bucket, objectKey, command.fileName());

            UUID eventId = UUID.randomUUID();
            Instant createdAt = Instant.now();

            var task = new ConversionTask(
                    fileId,
                    sourceObject,
                    eventId,
                    createdAt
            );

            var requestEvent = new ConversionRequestEvent(
                    eventId,
                    fileId,
                    bucket,
                    objectKey,
                    command.fileName()
            );

            String payload = objectMapper.writeValueAsString(requestEvent);

            var outboxEvent = new OutboxEvent(
                    eventId,
                    fileId,
                    OutboxEvent.CONVERSION_REQUESTED,
                    conversionProperties.requestTopic(),
                    payload,
                    createdAt,
                    createdAt
            );

            persistConversionTaskService.save(task, outboxEvent);

            return fileId;
        } catch (InvalidFileException exception) {
            throw exception;
        } catch (IOException | RuntimeException exception) {
            if (uploaded) {
                try {
                    objectStoragePort.delete(bucket, objectKey);
                } catch (RuntimeException cleanupException) {
                    exception.addSuppressed(cleanupException);
                }
            }
            throw new IllegalStateException("Failed to upload file", exception);
        } finally {
            if (tempFile != null) {
                try {
                    Files.deleteIfExists(tempFile);
                } catch (IOException exception) {
                    log.warn("Failed to delete temporary file: {}", tempFile, exception);
                }
            }
        }
    }
}