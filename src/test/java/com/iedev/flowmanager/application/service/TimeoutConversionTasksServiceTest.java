package com.iedev.flowmanager.application.service;

import com.iedev.flowmanager.application.port.out.ConversionTaskRepositoryPort;
import com.iedev.flowmanager.config.ConversionProperties;
import com.iedev.flowmanager.domain.model.ConversionStatus;
import com.iedev.flowmanager.domain.model.ConversionTask;
import com.iedev.flowmanager.domain.model.StorageObjectReference;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class TimeoutConversionTasksServiceTest {

    private static final Duration RETENTION_PERIOD = Duration.ofDays(7);
    private static final Duration REQUEST_TIMEOUT = Duration.ofMinutes(60);

    private static final Instant CREATED_AT =
            Instant.parse("2026-12-20T10:00:00Z");

    private static final Instant PUBLISHED_AT =
            CREATED_AT.plus(Duration.ofMinutes(1));

    @Mock
    private ConversionTaskRepositoryPort conversionTaskRepository;

    private TimeoutConversionTasksService service;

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

        service = new TimeoutConversionTasksService(
                conversionTaskRepository,
                properties
        );
    }

    @Test
    void shouldNotSaveTasksWhenNoExpiredTasksFound() {
        when(conversionTaskRepository.findExpiredProcessingTasks(any(), eq(50)))
                .thenReturn(List.of());

        service.failExpiredTasks();

        verify(conversionTaskRepository).findExpiredProcessingTasks(
                any(Instant.class),
                eq(50)
        );
        verify(conversionTaskRepository, never()).save(any());
    }

    @Test
    void shouldMarkExpiredTasksAsFailed() {
        var firstTask = createPublishedTask();
        var secondTask = createPublishedTask();

        when(conversionTaskRepository.findExpiredProcessingTasks(any(), eq(50)))
                .thenReturn(List.of(firstTask, secondTask));

        service.failExpiredTasks();

        assertEquals(ConversionStatus.FAILED, firstTask.getStatus());
        assertEquals(ConversionStatus.FAILED, secondTask.getStatus());

        assertEquals("CONVERSION_TIMEOUT", firstTask.getError().code());
        assertEquals("CONVERSION_TIMEOUT", secondTask.getError().code());

        assertEquals(
                firstTask.getCompletedAt().plus(RETENTION_PERIOD),
                firstTask.getExpiresAt()
        );

        assertEquals(
                secondTask.getCompletedAt().plus(RETENTION_PERIOD),
                secondTask.getExpiresAt()
        );

        verify(conversionTaskRepository, times(2)).save(any(ConversionTask.class));
    }

    @Test
    void shouldSaveOnlyTasksSuccessfullyMarkedAsFailed() {
        var processingTask = createPublishedTask();

        var completedTask = createPublishedTask();
        completedTask.complete(
                new StorageObjectReference(
                        "results",
                        "result/file.pdf",
                        "file.pdf"
                ),
                PUBLISHED_AT.plus(Duration.ofMinutes(10)),
                RETENTION_PERIOD
        );

        when(conversionTaskRepository.findExpiredProcessingTasks(any(), eq(50)))
                .thenReturn(List.of(processingTask, completedTask));

        service.failExpiredTasks();

        assertEquals(ConversionStatus.FAILED, processingTask.getStatus());
        assertEquals(ConversionStatus.COMPLETED, completedTask.getStatus());

        verify(conversionTaskRepository, times(1)).save(processingTask);
        verify(conversionTaskRepository, never()).save(completedTask);
    }

    @Test
    void shouldUseConfiguredTimeoutBatchSize() {
        var properties = new ConversionProperties(
                RETENTION_PERIOD,
                REQUEST_TIMEOUT,
                Duration.ofMinutes(1),
                25,
                Duration.ofMinutes(5),
                50,
                "to-convert",
                "converted",
                "converted-dlt"
        );

        service = new TimeoutConversionTasksService(
                conversionTaskRepository,
                properties
        );

        when(conversionTaskRepository.findExpiredProcessingTasks(any(), eq(25)))
                .thenReturn(List.of());

        service.failExpiredTasks();

        verify(conversionTaskRepository).findExpiredProcessingTasks(
                any(Instant.class),
                eq(25)
        );
    }

    private ConversionTask createPublishedTask() {
        var task = new ConversionTask(
                UUID.randomUUID(),
                new StorageObjectReference(
                        "uploads",
                        "source/file.pdf",
                        "file.pdf"
                ),
                UUID.randomUUID(),
                CREATED_AT
        );

        task.markRequestPublished(PUBLISHED_AT);

        return task;
    }
}