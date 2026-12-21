package com.iedev.flowmanager.domain.model;

import lombok.Getter;

import java.time.Duration;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * Представляет задачу конвертации файла и управляет её жизненным циклом.
 *
 * <p>Задача создаётся в статусе PROCESSING и может перейти
 * в один из терминальных статусов: COMPLETED или FAILED.</p>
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
     * Создаёт новую задачу конвертации в статусе PROCESSING.
     *
     * @param id уникальный идентификатор задачи
     * @param sourceObject ссылка на исходный файл в объектном хранилище
     * @param requestEventId идентификатор события запроса на конвертацию
     * @param createdAt время создания задачи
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
     * Отмечает запрос на конвертацию как опубликованный.
     *
     * @param publishedAt время успешной публикации запроса
     */
    public void markRequestPublished(Instant publishedAt) {
        Objects.requireNonNull(publishedAt, "publishedAt must not be null");

        if (requestPublishedAt != null) {
            throw new IllegalStateException("Request has already been published");
        }

        if (publishedAt.isBefore(createdAt)) {
            throw new IllegalArgumentException("publishedAt must not be before createdAt");
        }

        this.requestPublishedAt = publishedAt;
    }

    /**
     * Завершает задачу конвертации успешно.
     *
     * @param resultObject ссылка на сконвертированный файл
     * @param completedAt время завершения конвертации
     * @param retentionPeriod срок хранения результата
     * @return true, если задача переведена в COMPLETED, false, если она уже завершена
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
     * Переводит задачу конвертации в статус FAILED.
     *
     * @param error информация об ошибке конвертации
     * @param completedAt время завершения задачи с ошибкой
     * @param retentionPeriod срок хранения информации о задаче
     * @return true, если задача переведена в FAILED, false, если она уже завершена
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

    /**
     * Восстанавливает задачу после timeout на основании своевременно полученного
     * результата конвертации.
     *
     * @param resultObject ссылка на сконвертированный файл, null для FAILED
     * @param error ошибка конвертации, null для COMPLETED
     * @param completedAt время завершения конвертации в PDF Toolkit
     * @param retentionPeriod срок хранения результата или информации о задаче
     * @return true, если задача восстановлена, false, если она не завершена timeout
     */
    public boolean recoverFromTimeout(
            StorageObjectReference resultObject,
            TaskError error,
            Instant completedAt,
            Duration retentionPeriod
    ) {
        Objects.requireNonNull(completedAt, "completedAt must not be null");
        Objects.requireNonNull(retentionPeriod, "retentionPeriod must not be null");

        if (retentionPeriod.isNegative() || retentionPeriod.isZero()) {
            throw new IllegalArgumentException("retentionPeriod must be positive");
        }

        if (status != ConversionStatus.FAILED
            || this.error == null
            || !"CONVERSION_TIMEOUT".equals(this.error.code())) {
            return false;
        }

        if ((resultObject == null) == (error == null)) {
            throw new IllegalArgumentException(
                    "Exactly one of resultObject or error must be provided"
            );
        }

        this.resultObject = resultObject;
        this.error = error;
        this.completedAt = completedAt;
        this.expiresAt = completedAt.plus(retentionPeriod);
        this.status = error == null
                ? ConversionStatus.COMPLETED
                : ConversionStatus.FAILED;

        return true;
    }
}