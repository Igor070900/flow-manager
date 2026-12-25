package com.iedev.flowmanager.domain.model;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class ConversionTaskTest {

    private static final Duration RETENTION_PERIOD = Duration.ofDays(7);

    private UUID taskId;
    private UUID requestEventId;
    private Instant createdAt;
    private StorageObjectReference sourceObject;

    @BeforeEach
    void setUp() {
        taskId = UUID.randomUUID();
        requestEventId = UUID.randomUUID();
        createdAt = Instant.parse("2026-12-21T10:00:00Z");
        sourceObject = new StorageObjectReference(
                "uploads",
                "source/" + taskId,
                "document.pdf"
        );
    }

    @Test
    void shouldCreateTaskWithProcessingStatus() {
        var task = new ConversionTask(
                taskId,
                sourceObject,
                requestEventId,
                createdAt
        );

        assertEquals(taskId, task.getId());
        assertEquals(sourceObject, task.getSourceObject());
        assertEquals(requestEventId, task.getRequestEventId());
        assertEquals(createdAt, task.getCreatedAt());
        assertEquals(ConversionStatus.PROCESSING, task.getStatus());

        assertNull(task.getRequestPublishedAt());
        assertNull(task.getResultObject());
        assertNull(task.getCompletedAt());
        assertNull(task.getError());
        assertNull(task.getExpiresAt());
    }

    @Test
    void shouldRestoreTaskWithPersistedState() {
        var publishedAt = createdAt.plusSeconds(10);
        var completedAt = publishedAt.plus(Duration.ofMinutes(5));
        var resultObject = new StorageObjectReference(
                "results",
                "result/" + taskId,
                "document.pdf"
        );

        var task = ConversionTask.restore(
                taskId,
                sourceObject,
                requestEventId,
                createdAt,
                ConversionStatus.COMPLETED,
                publishedAt,
                resultObject,
                completedAt,
                null,
                completedAt.plus(RETENTION_PERIOD)
        );

        assertEquals(ConversionStatus.COMPLETED, task.getStatus());
        assertEquals(publishedAt, task.getRequestPublishedAt());
        assertEquals(resultObject, task.getResultObject());
        assertEquals(completedAt, task.getCompletedAt());
        assertNull(task.getError());
        assertEquals(completedAt.plus(RETENTION_PERIOD), task.getExpiresAt());
    }

    @Test
    void shouldMarkRequestAsPublished() {
        var task = createTask();
        var publishedAt = createdAt.plusSeconds(5);

        task.markRequestPublished(publishedAt);

        assertEquals(publishedAt, task.getRequestPublishedAt());
    }

    @Test
    void shouldRejectRepeatedRequestPublication() {
        var task = createTask();
        var publishedAt = createdAt.plusSeconds(5);

        task.markRequestPublished(publishedAt);

        assertThrows(
                IllegalStateException.class,
                () -> task.markRequestPublished(publishedAt.plusSeconds(1))
        );
    }

    @Test
    void shouldRejectRequestPublicationBeforeTaskCreation() {
        var task = createTask();

        assertThrows(
                IllegalArgumentException.class,
                () -> task.markRequestPublished(createdAt.minusSeconds(1))
        );

        assertNull(task.getRequestPublishedAt());
    }

    @Test
    void shouldCompleteProcessingTask() {
        var task = createTask();
        var resultObject = new StorageObjectReference(
                "results",
                "result/" + taskId,
                "document.pdf"
        );
        var completedAt = createdAt.plus(Duration.ofMinutes(5));

        boolean completed = task.complete(
                resultObject,
                completedAt,
                RETENTION_PERIOD
        );

        assertTrue(completed);
        assertEquals(ConversionStatus.COMPLETED, task.getStatus());
        assertEquals(resultObject, task.getResultObject());
        assertEquals(completedAt, task.getCompletedAt());
        assertEquals(completedAt.plus(RETENTION_PERIOD), task.getExpiresAt());
        assertNull(task.getError());
    }

    @Test
    void shouldNotCompleteAlreadyCompletedTask() {
        var task = createTask();
        var firstResult = new StorageObjectReference(
                "results",
                "result/first",
                "first.pdf"
        );
        var secondResult = new StorageObjectReference(
                "results",
                "result/second",
                "second.pdf"
        );
        var completedAt = createdAt.plus(Duration.ofMinutes(5));

        assertTrue(task.complete(firstResult, completedAt, RETENTION_PERIOD));

        boolean completedAgain = task.complete(
                secondResult,
                completedAt.plus(Duration.ofMinutes(1)),
                RETENTION_PERIOD
        );

        assertFalse(completedAgain);
        assertEquals(firstResult, task.getResultObject());
        assertEquals(completedAt, task.getCompletedAt());
    }

    @Test
    void shouldFailProcessingTask() {
        var task = createTask();
        var error = new TaskError(
                "CONVERSION_FAILED",
                "Conversion failed"
        );
        var completedAt = createdAt.plus(Duration.ofMinutes(5));

        boolean failed = task.fail(error, completedAt, RETENTION_PERIOD);

        assertTrue(failed);
        assertEquals(ConversionStatus.FAILED, task.getStatus());
        assertEquals(error, task.getError());
        assertEquals(completedAt, task.getCompletedAt());
        assertEquals(completedAt.plus(RETENTION_PERIOD), task.getExpiresAt());
        assertNull(task.getResultObject());
    }

    @Test
    void shouldNotFailAlreadyCompletedTask() {
        var task = createTask();
        var resultObject = new StorageObjectReference(
                "results",
                "result/" + taskId,
                "document.pdf"
        );
        var completedAt = createdAt.plus(Duration.ofMinutes(5));

        assertTrue(task.complete(resultObject, completedAt, RETENTION_PERIOD));

        boolean failed = task.fail(
                new TaskError("CONVERSION_FAILED", "Conversion failed"),
                completedAt.plus(Duration.ofMinutes(1)),
                RETENTION_PERIOD
        );

        assertFalse(failed);
        assertEquals(ConversionStatus.COMPLETED, task.getStatus());
        assertEquals(resultObject, task.getResultObject());
        assertNull(task.getError());
    }

    @Test
    void shouldRecoverTimedOutTaskAsCompleted() {
        var task = createTimedOutTask();
        var resultObject = new StorageObjectReference(
                "results",
                "result/" + taskId,
                "document.pdf"
        );
        var completedAt = createdAt.plus(Duration.ofMinutes(30));

        boolean recovered = task.recoverFromTimeout(
                resultObject,
                null,
                completedAt,
                RETENTION_PERIOD
        );

        assertTrue(recovered);
        assertEquals(ConversionStatus.COMPLETED, task.getStatus());
        assertEquals(resultObject, task.getResultObject());
        assertNull(task.getError());
        assertEquals(completedAt, task.getCompletedAt());
        assertEquals(completedAt.plus(RETENTION_PERIOD), task.getExpiresAt());
    }

    @Test
    void shouldRecoverTimedOutTaskAsFailed() {
        var task = createTimedOutTask();
        var error = new TaskError(
                "CONVERSION_FAILED",
                "Conversion failed"
        );
        var completedAt = createdAt.plus(Duration.ofMinutes(30));

        boolean recovered = task.recoverFromTimeout(
                null,
                error,
                completedAt,
                RETENTION_PERIOD
        );

        assertTrue(recovered);
        assertEquals(ConversionStatus.FAILED, task.getStatus());
        assertNull(task.getResultObject());
        assertEquals(error, task.getError());
        assertEquals(completedAt, task.getCompletedAt());
        assertEquals(completedAt.plus(RETENTION_PERIOD), task.getExpiresAt());
    }

    @Test
    void shouldNotRecoverTaskWithoutTimeoutError() {
        var task = createTask();
        var error = new TaskError(
                "CONVERSION_FAILED",
                "Conversion failed"
        );

        assertTrue(task.fail(error, createdAt.plus(Duration.ofMinutes(5)), RETENTION_PERIOD));

        boolean recovered = task.recoverFromTimeout(
                new StorageObjectReference(
                        "results",
                        "result/" + taskId,
                        "document.pdf"
                ),
                null,
                createdAt.plus(Duration.ofMinutes(10)),
                RETENTION_PERIOD
        );

        assertFalse(recovered);
        assertEquals(ConversionStatus.FAILED, task.getStatus());
        assertEquals(error, task.getError());
    }

    @Test
    void shouldNotRecoverProcessingTask() {
        var task = createTask();

        boolean recovered = task.recoverFromTimeout(
                new StorageObjectReference(
                        "results",
                        "result/" + taskId,
                        "document.pdf"
                ),
                null,
                createdAt.plus(Duration.ofMinutes(10)),
                RETENTION_PERIOD
        );

        assertFalse(recovered);
        assertEquals(ConversionStatus.PROCESSING, task.getStatus());
    }

    @Test
    void shouldRejectRecoveryWithoutResultOrError() {
        var task = createTimedOutTask();

        assertThrows(
                IllegalArgumentException.class,
                () -> task.recoverFromTimeout(
                        null,
                        null,
                        createdAt.plus(Duration.ofMinutes(10)),
                        RETENTION_PERIOD
                )
        );
    }

    @Test
    void shouldRejectRecoveryWithBothResultAndError() {
        var task = createTimedOutTask();
        var resultObject = new StorageObjectReference(
                "results",
                "result/" + taskId,
                "document.pdf"
        );
        var error = new TaskError(
                "CONVERSION_FAILED",
                "Conversion failed"
        );

        assertThrows(
                IllegalArgumentException.class,
                () -> task.recoverFromTimeout(
                        resultObject,
                        error,
                        createdAt.plus(Duration.ofMinutes(10)),
                        RETENTION_PERIOD
                )
        );
    }

    private ConversionTask createTask() {
        return new ConversionTask(
                taskId,
                sourceObject,
                requestEventId,
                createdAt
        );
    }

    private ConversionTask createTimedOutTask() {
        var task = createTask();

        task.fail(
                new TaskError(
                        "CONVERSION_TIMEOUT",
                        "Conversion timeout"
                ),
                createdAt.plus(Duration.ofMinutes(60)),
                RETENTION_PERIOD
        );

        return task;
    }
}