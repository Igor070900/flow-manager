package com.iedev.flowmanager.application.service;

import com.iedev.flowmanager.application.port.out.ConversionTaskRepositoryPort;
import com.iedev.flowmanager.application.port.out.OutboxEventRepositoryPort;
import com.iedev.flowmanager.domain.model.ConversionTask;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class MarkConversionRequestPublishedServiceTest {

    @Mock
    private OutboxEventRepositoryPort outboxEventRepository;

    @Mock
    private ConversionTaskRepositoryPort conversionTaskRepository;

    @Mock
    private ConversionTask task;

    @InjectMocks
    private MarkConversionRequestPublishedService service;

    private UUID eventId;
    private UUID aggregateId;
    private UUID lockToken;
    private Instant publishedAt;

    @BeforeEach
    void setUp() {
        eventId = UUID.randomUUID();
        aggregateId = UUID.randomUUID();
        lockToken = UUID.randomUUID();
        publishedAt = Instant.now();
    }

    @Test
    void markPublished_shouldUpdateOutboxEventAndConversionTask() {
        when(outboxEventRepository.markPublished(
                eventId, lockToken, publishedAt
        )).thenReturn(true);

        when(conversionTaskRepository.findByIdForUpdate(aggregateId))
                .thenReturn(Optional.of(task));

        boolean result = service.markPublished(
                eventId, aggregateId, lockToken, publishedAt
        );

        assertTrue(result);

        verify(outboxEventRepository).markPublished(
                eventId, lockToken, publishedAt
        );
        verify(conversionTaskRepository).findByIdForUpdate(aggregateId);
        verify(task).markRequestPublished(publishedAt);
        verify(conversionTaskRepository).save(task);

        verifyNoMoreInteractions(
                outboxEventRepository,
                conversionTaskRepository,
                task
        );
    }

    @Test
    void markPublished_shouldReturnFalseWhenOutboxEventWasNotUpdated() {
        when(outboxEventRepository.markPublished(
                eventId, lockToken, publishedAt
        )).thenReturn(false);

        boolean result = service.markPublished(
                eventId, aggregateId, lockToken, publishedAt
        );

        assertFalse(result);

        verify(outboxEventRepository).markPublished(
                eventId, lockToken, publishedAt
        );

        verifyNoMoreInteractions(outboxEventRepository);
        verifyNoInteractions(conversionTaskRepository, task);
    }

    @Test
    void markPublished_shouldThrowExceptionWhenTaskNotFound() {
        when(outboxEventRepository.markPublished(
                eventId, lockToken, publishedAt
        )).thenReturn(true);

        when(conversionTaskRepository.findByIdForUpdate(aggregateId))
                .thenReturn(Optional.empty());

        assertThrows(
                IllegalStateException.class,
                () -> service.markPublished(
                        eventId, aggregateId, lockToken, publishedAt
                )
        );

        verify(outboxEventRepository).markPublished(
                eventId, lockToken, publishedAt
        );
        verify(conversionTaskRepository).findByIdForUpdate(aggregateId);

        verifyNoMoreInteractions(
                outboxEventRepository,
                conversionTaskRepository
        );
        verifyNoInteractions(task);
    }
}