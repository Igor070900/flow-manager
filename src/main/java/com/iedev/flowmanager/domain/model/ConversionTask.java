package com.iedev.flowmanager.domain.model;

import lombok.Getter;

import java.time.Duration;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * Represents a file conversion task and its lifecycle.
 *
 * <p>A task starts in PROCESSING state and can transition
 * to either COMPLETED or FAILED state.</p>
 */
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

    /**
     * Creates a new conversion task in PROCESSING state.
     *
     * @param id unique task identifier
     * @param sourceObject reference to the source file in object storage
     * @param requestEventId identifier of the conversion request event
     * @param createdAt task creation timestamp
     */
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

    /**
     * Восстанавливает задачу конвертации из сохранённого состояния.
     *
     * @param id уникальный идентификатор задачи
     * @param sourceObject ссылка на исходный файл
     * @param requestEventId идентификатор события запроса
     * @param createdAt время создания задачи
     * @param status текущий статус задачи
     * @param requestPublishedAt время публикации запроса
     * @param resultObject ссылка на результат конвертации
     * @param completedAt время завершения задачи
     * @param error информация об ошибке
     * @param expiresAt время истечения срока хранения
     * @return восстановленная задача
     */
    public static ConversionTask restore(
            UUID id,
            StorageObjectReference sourceObject,
            UUID requestEventId,
            Instant createdAt,
            ConversionStatus status,
            Instant requestPublishedAt,
            StorageObjectReference resultObject,
            Instant completedAt,
            TaskError error,
            Instant expiresAt
    ) {
        var task = new ConversionTask(id, sourceObject, requestEventId, createdAt);

        task.status = Objects.requireNonNull(status, "status must not be null");
        task.requestPublishedAt = requestPublishedAt;
        task.resultObject = resultObject;
        task.completedAt = completedAt;
        task.error = error;
        task.expiresAt = expiresAt;

        return task;
    }

    /**
     * Marks the conversion request as published.
     *
     * @param publishedAt publication timestamp
     * @return true if the publication timestamp was set, false otherwise
     */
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

    /**
     * Completes the task successfully.
     *
     * @param resultObject reference to the converted file
     * @param completedAt completion timestamp
     * @param retentionPeriod result retention period
     * @return true if the task was completed, false if it was already terminal
     */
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

    /**
     * Marks the task as failed.
     *
     * @param error error details
     * @param completedAt failure timestamp
     * @param retentionPeriod task retention period
     * @return true if the task was failed, false if it was already terminal
     */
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