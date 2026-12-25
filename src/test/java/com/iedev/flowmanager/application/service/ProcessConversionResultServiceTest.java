package com.iedev.flowmanager.application.service;

import com.iedev.flowmanager.application.event.ConversionResultEvent;
import com.iedev.flowmanager.application.port.out.ConversionTaskRepositoryPort;
import com.iedev.flowmanager.application.port.out.InboxEventRepositoryPort;
import com.iedev.flowmanager.application.port.out.StorageCleanupRepositoryPort;
import com.iedev.flowmanager.config.ConversionProperties;
import com.iedev.flowmanager.domain.model.ConversionStatus;
import com.iedev.flowmanager.domain.model.ConversionTask;
import com.iedev.flowmanager.domain.model.StorageObjectReference;
import com.iedev.flowmanager.domain.model.TaskError;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ProcessConversionResultServiceTest {

    private static final Duration RETENTION_PERIOD = Duration.ofDays(7);
    private static final Duration REQUEST_TIMEOUT = Duration.ofMinutes(60);

    private static final Instant CREATED_AT =
            Instant.parse("2026-12-20T10:00:00Z");

    private static final Instant PUBLISHED_AT =
            CREATED_AT.plus(Duration.ofMinutes(1));

    private static final UUID TASK_ID = UUID.randomUUID();
    private static final UUID REQUEST_EVENT_ID = UUID.randomUUID();

    private static final String PAYLOAD = "{\"status\":\"COMPLETED\"}";

    @Mock
    private ConversionTaskRepositoryPort conversionTaskRepository;

    @Mock
    private InboxEventRepositoryPort inboxEventRepository;

    @Mock
    private StorageCleanupRepositoryPort storageCleanupRepository;

    private ProcessConversionResultService service;

    @BeforeEach
    void setUp() {
        var properties = new ConversionProperties(
                RETENTION_PERIOD,
                REQUEST_TIMEOUT,
                Duration.ofMinutes(1),
                50,
                Duration.ofMinutes(5),
                50,
                "to-convert",
                "converted",
                "converted-dlt"
        );

        service = new ProcessConversionResultService(
                conversionTaskRepository,
                inboxEventRepository,
                properties,
                storageCleanupRepository
        );
    }

    @Test
    void shouldMarkTaskAsCompletedWhenSuccessfulResultReceived() {
        var task = createPublishedTask();
        var event = completedEvent(PUBLISHED_AT.plus(Duration.ofMinutes(10)));

        when(conversionTaskRepository.findByRequestEventId(REQUEST_EVENT_ID))
                .thenReturn(Optional.of(task));
        when(inboxEventRepository.saveIfAbsent(any())).thenReturn(true);

        service.process(event, PAYLOAD);

        assertEquals(ConversionStatus.COMPLETED, task.getStatus());
        assertEquals(
                new StorageObjectReference("results", "result/file.pdf", "file.pdf"),
                task.getResultObject()
        );
        assertEquals(event.completedAt(), task.getCompletedAt());
        assertEquals(
                event.completedAt().plus(RETENTION_PERIOD),
                task.getExpiresAt()
        );

        verify(conversionTaskRepository).save(task);
        verify(inboxEventRepository).saveIfAbsent(any());
        verifyNoInteractions(storageCleanupRepository);
    }

    @Test
    void shouldMarkTaskAsFailedWhenFailedResultReceived() {
        var task = createPublishedTask();
        var event = failedEvent(PUBLISHED_AT.plus(Duration.ofMinutes(10)));

        when(conversionTaskRepository.findByRequestEventId(REQUEST_EVENT_ID))
                .thenReturn(Optional.of(task));
        when(inboxEventRepository.saveIfAbsent(any())).thenReturn(true);

        service.process(event, PAYLOAD);

        assertEquals(ConversionStatus.FAILED, task.getStatus());
        assertEquals(
                new TaskError("CONVERSION_FAILED", "Conversion failed"),
                task.getError()
        );
        assertEquals(event.completedAt(), task.getCompletedAt());

        verify(conversionTaskRepository).save(task);
        verify(inboxEventRepository).saveIfAbsent(any());
        verifyNoInteractions(storageCleanupRepository);
    }

    @Test
    void shouldSaveUnknownTaskEventWhenTaskDoesNotExist() {
        var event = completedEvent(PUBLISHED_AT.plus(Duration.ofMinutes(10)));

        when(conversionTaskRepository.findByRequestEventId(REQUEST_EVENT_ID))
                .thenReturn(Optional.empty());
        when(inboxEventRepository.saveIfAbsent(any())).thenReturn(true);

        service.process(event, PAYLOAD);

        verify(inboxEventRepository).saveIfAbsent(any());
        verify(conversionTaskRepository, never()).save(any());
        verifyNoInteractions(storageCleanupRepository);
    }

    @Test
    void shouldIgnoreDuplicateEventWhenInboxEventAlreadyExists() {
        var task = createPublishedTask();
        var event = completedEvent(PUBLISHED_AT.plus(Duration.ofMinutes(10)));

        when(conversionTaskRepository.findByRequestEventId(REQUEST_EVENT_ID))
                .thenReturn(Optional.of(task));
        when(inboxEventRepository.saveIfAbsent(any())).thenReturn(false);

        service.process(event, PAYLOAD);

        assertEquals(ConversionStatus.PROCESSING, task.getStatus());

        verify(inboxEventRepository).saveIfAbsent(any());
        verify(conversionTaskRepository, never()).save(any());
        verifyNoInteractions(storageCleanupRepository);
    }

    @Test
    void shouldSaveLateResultAndEnqueueCleanupWhenResultCompletedAfterDeadline() {
        var task = createPublishedTask();
        var event = completedEvent(PUBLISHED_AT.plus(REQUEST_TIMEOUT).plusSeconds(1));

        when(conversionTaskRepository.findByRequestEventId(REQUEST_EVENT_ID))
                .thenReturn(Optional.of(task));
        when(inboxEventRepository.saveIfAbsent(any())).thenReturn(true);

        service.process(event, PAYLOAD);

        assertEquals(ConversionStatus.FAILED, task.getStatus());
        assertEquals("CONVERSION_TIMEOUT", task.getError().code());

        verify(inboxEventRepository).saveIfAbsent(any());
        verify(conversionTaskRepository).save(task);
        verify(storageCleanupRepository).enqueue(
                eq("results"),
                eq("result/file.pdf"),
                any(Instant.class)
        );
    }

    @Test
    void shouldSaveLateResultAndEnqueueCleanupWhenTaskAlreadyCompleted() {
        var task = createPublishedTask();
        task.complete(
                new StorageObjectReference("results", "old/result.pdf", "result.pdf"),
                PUBLISHED_AT.plus(Duration.ofMinutes(5)),
                RETENTION_PERIOD
        );

        var event = completedEvent(PUBLISHED_AT.plus(Duration.ofMinutes(10)));

        when(conversionTaskRepository.findByRequestEventId(REQUEST_EVENT_ID))
                .thenReturn(Optional.of(task));
        when(inboxEventRepository.saveIfAbsent(any())).thenReturn(true);

        service.process(event, PAYLOAD);

        assertEquals(
                new StorageObjectReference("results", "old/result.pdf", "result.pdf"),
                task.getResultObject()
        );

        verify(inboxEventRepository).saveIfAbsent(any());
        verify(conversionTaskRepository, never()).save(any());
        verify(storageCleanupRepository).enqueue(
                eq("results"),
                eq("result/file.pdf"),
                any(Instant.class)
        );
    }

    @Test
    void shouldRecoverTaskFromTimeoutWhenSuccessfulResultCompletedBeforeDeadline() {
        var task = createPublishedTask();

        task.fail(
                new TaskError("CONVERSION_TIMEOUT", "Timeout"),
                PUBLISHED_AT.plus(REQUEST_TIMEOUT).plus(Duration.ofMinutes(1)),
                RETENTION_PERIOD
        );

        var event = completedEvent(PUBLISHED_AT.plus(Duration.ofMinutes(30)));

        when(conversionTaskRepository.findByRequestEventId(REQUEST_EVENT_ID))
                .thenReturn(Optional.of(task));
        when(inboxEventRepository.saveIfAbsent(any())).thenReturn(true);

        service.process(event, PAYLOAD);

        assertEquals(ConversionStatus.COMPLETED, task.getStatus());
        assertEquals(
                new StorageObjectReference("results", "result/file.pdf", "file.pdf"),
                task.getResultObject()
        );
        assertNull(task.getError());
        assertEquals(event.completedAt(), task.getCompletedAt());

        verify(conversionTaskRepository).save(task);
        verify(inboxEventRepository).saveIfAbsent(any());
        verifyNoInteractions(storageCleanupRepository);
    }

    @Test
    void shouldRecoverTaskFromTimeoutWhenFailedResultCompletedBeforeDeadline() {
        var task = createPublishedTask();

        task.fail(
                new TaskError("CONVERSION_TIMEOUT", "Timeout"),
                PUBLISHED_AT.plus(REQUEST_TIMEOUT).plus(Duration.ofMinutes(1)),
                RETENTION_PERIOD
        );

        var event = failedEvent(PUBLISHED_AT.plus(Duration.ofMinutes(30)));

        when(conversionTaskRepository.findByRequestEventId(REQUEST_EVENT_ID))
                .thenReturn(Optional.of(task));
        when(inboxEventRepository.saveIfAbsent(any())).thenReturn(true);

        service.process(event, PAYLOAD);

        assertEquals(ConversionStatus.FAILED, task.getStatus());
        assertEquals("CONVERSION_FAILED", task.getError().code());
        assertEquals(event.completedAt(), task.getCompletedAt());

        verify(conversionTaskRepository).save(task);
        verify(inboxEventRepository).saveIfAbsent(any());
        verifyNoInteractions(storageCleanupRepository);
    }

    private ConversionTask createPublishedTask() {
        var task = new ConversionTask(
                TASK_ID,
                new StorageObjectReference("uploads", "source/file.pdf", "file.pdf"),
                REQUEST_EVENT_ID,
                CREATED_AT
        );

        task.markRequestPublished(PUBLISHED_AT);

        return task;
    }

    private ConversionResultEvent completedEvent(Instant completedAt) {
        return new ConversionResultEvent(
                UUID.randomUUID(),
                REQUEST_EVENT_ID,
                "COMPLETED",
                new ConversionResultEvent.ResultObject(
                        "results",
                        "result/file.pdf",
                        "file.pdf"
                ),
                null,
                null,
                completedAt
        );
    }

    private ConversionResultEvent failedEvent(Instant completedAt) {
        return new ConversionResultEvent(
                UUID.randomUUID(),
                REQUEST_EVENT_ID,
                "FAILED",
                null,
                null,
                new ConversionResultEvent.ErrorDetails(
                        "CONVERSION_FAILED",
                        "Conversion failed"
                ),
                completedAt
        );
    }
}