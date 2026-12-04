
package com.iedev.flowmanager.domain.model;

import lombok.Getter;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

@Getter
public class ConversionTask {

    private final UUID id;
    private final String originalFileName;
    private final StorageObjectReference sourceObject;
    private final UUID requestEventId;
    private final Instant createdAt;

    private ConversionStatus status;
    private Instant requestPublishedAt;
    private StorageObjectReference resultObject;
    private Instant completedAt;
    private TaskError error;

    public ConversionTask(
            UUID id,
            String originalFileName,
            StorageObjectReference sourceObject,
            UUID requestEventId,
            Instant createdAt
    ) {
        this.id = Objects.requireNonNull(id, "id must not be null");
        this.originalFileName = Objects.requireNonNull(
                originalFileName, "originalFileName must not be null"
        );
        this.sourceObject = Objects.requireNonNull(
                sourceObject, "sourceObject must not be null"
        );
        this.requestEventId = Objects.requireNonNull(
                requestEventId, "requestEventId must not be null"
        );
        this.createdAt = Objects.requireNonNull(
                createdAt, "createdAt must not be null"
        );

        if (originalFileName.isBlank()) {
            throw new IllegalArgumentException("originalFileName must not be blank");
        }

        this.status = ConversionStatus.PROCESSING;
    }

    public void markRequestPublished(Instant publishedAt) {
        Objects.requireNonNull(publishedAt, "publishedAt must not be null");

        if (requestPublishedAt != null) {
            throw new IllegalStateException("Request has already been published");
        }

        if (status != ConversionStatus.PROCESSING) {
            throw new IllegalStateException("Task is not processing");
        }

        if (publishedAt.isBefore(createdAt)) {
            throw new IllegalArgumentException("publishedAt must not be before createdAt");
        }

        this.requestPublishedAt = publishedAt;
    }

    public boolean complete(
            StorageObjectReference resultObject,
            Instant completedAt
    ) {
        Objects.requireNonNull(resultObject, "resultObject must not be null");
        Objects.requireNonNull(completedAt, "completedAt must not be null");

        if (status != ConversionStatus.PROCESSING) {
            return false;
        }

        this.resultObject = resultObject;
        this.completedAt = completedAt;
        this.status = ConversionStatus.COMPLETED;

        return true;
    }

    public boolean fail(TaskError error, Instant completedAt) {
        Objects.requireNonNull(error, "error must not be null");
        Objects.requireNonNull(completedAt, "completedAt must not be null");

        if (status != ConversionStatus.PROCESSING) {
            return false;
        }

        this.error = error;
        this.completedAt = completedAt;
        this.status = ConversionStatus.FAILED;

        return true;
    }
}