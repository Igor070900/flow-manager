package com.iedev.flowmanager.application.service;

import com.iedev.flowmanager.application.port.out.ConversionTaskRepositoryPort;
import com.iedev.flowmanager.domain.exception.ConversionTaskNotFoundException;
import com.iedev.flowmanager.domain.model.ConversionTask;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class GetConversionStatusServiceTest {

    @Mock
    private ConversionTaskRepositoryPort conversionTaskRepositoryPort;

    @InjectMocks
    private GetConversionStatusService service;

    private UUID fileId;
    private ConversionTask task;

    @BeforeEach
    void setUp() {
        fileId = UUID.randomUUID();
        task = org.mockito.Mockito.mock(ConversionTask.class);
    }

    @Test
    void getStatus_shouldReturnTaskWhenFound() {
        when(conversionTaskRepositoryPort.findById(fileId))
                .thenReturn(Optional.of(task));

        ConversionTask result = service.getStatus(fileId);

        assertSame(task, result);
        verify(conversionTaskRepositoryPort).findById(fileId);
        verifyNoMoreInteractions(conversionTaskRepositoryPort);
    }

    @Test
    void getStatus_shouldThrowExceptionWhenTaskNotFound() {
        when(conversionTaskRepositoryPort.findById(fileId))
                .thenReturn(Optional.empty());

        assertThrows(
                ConversionTaskNotFoundException.class,
                () -> service.getStatus(fileId)
        );

        verify(conversionTaskRepositoryPort).findById(fileId);
        verifyNoMoreInteractions(conversionTaskRepositoryPort);
    }
}