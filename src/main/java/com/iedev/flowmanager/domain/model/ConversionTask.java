package com.iedev.flowmanager.domain.model;

import lombok.Getter;

import java.time.Duration;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

@Getter
public class ConversionTask {

    private final UUID id;
    private final StorageObjectReference sourceObject;
    private final UUID requestEventId;
    private final Instant createdAt;

    private ConversionStatus status;
    private Instant requestPublishedAt;
    private StorageObjectReference resultObject;
    private Instant completedAt;
    private TaskError error;
    private Instant expiresAt;

    public ConversionTask(
            UUID id,
            StorageObjectReference sourceObject,
            UUID requestEventId,
            Instant createdAt
    ) {
        this.id = Objects.requireNonNull(id, "id must not be null");
        this.sourceObject = Objects.requireNonNull(
                sourceObject, "sourceObject must not be null"
        );
        this.requestEventId = Objects.requireNonNull(
                requestEventId, "requestEventId must not be null"
        );
        this.createdAt = Objects.requireNonNull(
                createdAt, "createdAt must not be null"
        );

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
            Instant completedAt,
            Duration retentionPeriod
    ) {
        Objects.requireNonNull(resultObject, "resultObject must not be null");
        Objects.requireNonNull(completedAt, "completedAt must not be null");
        Objects.requireNonNull(retentionPeriod, "retentionPeriod must not be null");

        if (retentionPeriod.isNegative() || retentionPeriod.isZero()) {
            throw new IllegalArgumentException("retentionPeriod must be positive");
        }
        if (status != ConversionStatus.PROCESSING) {
            return false;
        }

        this.resultObject = resultObject;
        this.completedAt = completedAt;
        this.expiresAt = completedAt.plus(retentionPeriod);
        this.status = ConversionStatus.COMPLETED;

        return true;
    }

    public boolean fail(TaskError error, Instant completedAt, Duration retentionPeriod) {
        Objects.requireNonNull(error, "error must not be null");
        Objects.requireNonNull(completedAt, "completedAt must not be null");
        Objects.requireNonNull(retentionPeriod, "retentionPeriod must not be null");

        if (retentionPeriod.isNegative() || retentionPeriod.isZero()) {
            throw new IllegalArgumentException("retentionPeriod must be positive");
        }
        if (status != ConversionStatus.PROCESSING) {
            return false;
        }

        this.error = error;
        this.completedAt = completedAt;
        this.expiresAt = completedAt.plus(retentionPeriod);
        this.status = ConversionStatus.FAILED;

        return true;
    }
}