package com.iedev.flowmanager.application.service;

import com.iedev.flowmanager.application.port.out.ConversionTaskRepositoryPort;
import com.iedev.flowmanager.application.port.out.OutboxEventRepositoryPort;
import com.iedev.flowmanager.domain.model.ConversionTask;
import com.iedev.flowmanager.domain.model.OutboxEvent;
import com.iedev.flowmanager.domain.model.StorageObjectReference;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;

@ExtendWith(MockitoExtension.class)
class PersistConversionTaskServiceTest {

    @Mock
    private ConversionTaskRepositoryPort conversionTaskRepositoryPort;

    @Mock
    private OutboxEventRepositoryPort outboxEventRepositoryPort;

    @InjectMocks
    private PersistConversionTaskService service;

    private ConversionTask task;
    private OutboxEvent event;

    @BeforeEach
    void setUp() {
        UUID taskId = UUID.randomUUID();
        Instant now = Instant.now();

        StorageObjectReference sourceObject = new StorageObjectReference(
                "uploads",
                "source/" + taskId,
                "document.pdf"
        );

        task = new ConversionTask(
                taskId,
                sourceObject,
                UUID.randomUUID(),
                now
        );

        event = new OutboxEvent(
                UUID.randomUUID(),
                taskId,
                OutboxEvent.CONVERSION_REQUESTED,
                "to-convert",
                "{\"eventId\":\"" + UUID.randomUUID() + "\"}",
                now,
                now
        );
    }

    @Test
    void save_shouldSaveTaskAndOutboxEvent() {
        service.save(task, event);

        verify(conversionTaskRepositoryPort).save(task);
        verify(outboxEventRepositoryPort).save(event);

        verifyNoMoreInteractions(
                conversionTaskRepositoryPort,
                outboxEventRepositoryPort
        );
    }

    @Test
    void save_shouldPropagateExceptionWhenOutboxSaveFails() {
        RuntimeException exception = new RuntimeException(
                "Outbox persistence failed"
        );

        doThrow(exception)
                .when(outboxEventRepositoryPort)
                .save(event);

        RuntimeException actualException = assertThrows(
                RuntimeException.class,
                () -> service.save(task, event)
        );

        assertSame(exception, actualException);

        verify(conversionTaskRepositoryPort).save(task);
        verify(outboxEventRepositoryPort).save(event);

        verifyNoMoreInteractions(
                conversionTaskRepositoryPort,
                outboxEventRepositoryPort
        );
    }
}