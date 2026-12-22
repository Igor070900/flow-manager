package com.iedev.flowmanager.application.service;

import com.iedev.flowmanager.application.port.out.ConversionTaskRepositoryPort;
import com.iedev.flowmanager.application.port.out.StorageCleanupRepositoryPort;
import com.iedev.flowmanager.config.ConversionProperties;
import com.iedev.flowmanager.domain.model.ConversionTask;
import com.iedev.flowmanager.domain.model.StorageObjectReference;
import com.iedev.flowmanager.domain.model.TaskError;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class RetentionCleanupServiceTest {

    private static final Duration RETENTION_PERIOD = Duration.ofDays(7);
    private static final Duration REQUEST_TIMEOUT = Duration.ofMinutes(60);

    private static final Instant CREATED_AT =
            Instant.parse("2026-12-20T10:00:00Z");

    @Mock
    private ConversionTaskRepositoryPort conversionTaskRepository;

    @Mock
    private StorageCleanupRepositoryPort storageCleanupRepository;

    private RetentionCleanupService service;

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

        service = new RetentionCleanupService(
                conversionTaskRepository,
                storageCleanupRepository,
                properties
        );
    }

    @Test
    void shouldDoNothingWhenNoExpiredTasksFound() {
        when(conversionTaskRepository.findExpiredCompletedTasks(any(), eq(50)))
                .thenReturn(List.of());

        service.processExpiredTasks();

        verify(conversionTaskRepository).findExpiredCompletedTasks(
                any(Instant.class),
                eq(50)
        );
        verifyNoInteractions(storageCleanupRepository);
        verify(conversionTaskRepository, never()).deleteById(any());
    }

    @Test
    void shouldEnqueueSourceAndResultObjectsBeforeDeletingTask() {
        var sourceObject = new StorageObjectReference(
                "uploads",
                "source/file.pdf",
                "file.pdf"
        );

        var resultObject = new StorageObjectReference(
                "results",
                "result/file.pdf",
                "file.pdf"
        );

        var task = createTask(sourceObject, resultObject);

        when(conversionTaskRepository.findExpiredCompletedTasks(any(), eq(50)))
                .thenReturn(List.of(task));

        service.processExpiredTasks();

        InOrder inOrder = inOrder(storageCleanupRepository, conversionTaskRepository);

        inOrder.verify(storageCleanupRepository).enqueue(
                eq("uploads"),
                eq("source/file.pdf"),
                any(Instant.class)
        );

        inOrder.verify(storageCleanupRepository).enqueue(
                eq("results"),
                eq("result/file.pdf"),
                any(Instant.class)
        );

        inOrder.verify(conversionTaskRepository).deleteById(task.getId());

        verifyNoMoreInteractions(storageCleanupRepository);
    }

    @Test
    void shouldEnqueueOnlySourceObjectWhenResultObjectIsAbsent() {
        var sourceObject = new StorageObjectReference(
                "uploads",
                "source/file.pdf",
                "file.pdf"
        );

        var task = createTask(sourceObject, null);

        when(conversionTaskRepository.findExpiredCompletedTasks(any(), eq(50)))
                .thenReturn(List.of(task));

        service.processExpiredTasks();

        verify(storageCleanupRepository).enqueue(
                eq("uploads"),
                eq("source/file.pdf"),
                any(Instant.class)
        );

        verify(storageCleanupRepository, times(1)).enqueue(
                any(String.class),
                any(String.class),
                any(Instant.class)
        );

        verify(conversionTaskRepository).deleteById(task.getId());
    }

    @Test
    void shouldProcessAllExpiredTasks() {
        var firstTask = createTask(
                new StorageObjectReference("uploads", "source/first.pdf", "first.pdf"),
                new StorageObjectReference("results", "result/first.pdf", "first.pdf")
        );

        var secondTask = createTask(
                new StorageObjectReference("uploads", "source/second.pdf", "second.pdf"),
                null
        );

        when(conversionTaskRepository.findExpiredCompletedTasks(any(), eq(50)))
                .thenReturn(List.of(firstTask, secondTask));

        service.processExpiredTasks();

        verify(storageCleanupRepository, times(3)).enqueue(
                any(String.class),
                any(String.class),
                any(Instant.class)
        );

        verify(conversionTaskRepository).deleteById(firstTask.getId());
        verify(conversionTaskRepository).deleteById(secondTask.getId());
    }

    @Test
    void shouldUseConfiguredRetentionBatchSize() {
        var properties = new ConversionProperties(
                RETENTION_PERIOD,
                REQUEST_TIMEOUT,
                Duration.ofMinutes(1),
                50,
                Duration.ofMinutes(5),
                25,
                "to-convert",
                "converted",
                "converted-dlt"
        );

        service = new RetentionCleanupService(
                conversionTaskRepository,
                storageCleanupRepository,
                properties
        );

        when(conversionTaskRepository.findExpiredCompletedTasks(any(), eq(25)))
                .thenReturn(List.of());

        service.processExpiredTasks();

        verify(conversionTaskRepository).findExpiredCompletedTasks(
                any(Instant.class),
                eq(25)
        );
    }

    private ConversionTask createTask(
            StorageObjectReference sourceObject,
            StorageObjectReference resultObject
    ) {
        var task = new ConversionTask(
                UUID.randomUUID(),
                sourceObject,
                UUID.randomUUID(),
                CREATED_AT
        );

        if (resultObject != null) {
            task.complete(
                    resultObject,
                    CREATED_AT.plus(Duration.ofHours(1)),
                    RETENTION_PERIOD
            );
        } else {
            task.fail(
                    new TaskError("CONVERSION_FAILED", "Conversion failed"),
                    CREATED_AT.plus(Duration.ofHours(1)),
                    RETENTION_PERIOD
            );
        }

        return task;
    }
}