package com.iedev.flowmanager.application.service;

import com.iedev.flowmanager.application.port.out.ConversionTaskRepositoryPort;
import com.iedev.flowmanager.application.port.out.ObjectStoragePort;
import com.iedev.flowmanager.domain.exception.ConversionResultNotAvailableException;
import com.iedev.flowmanager.domain.exception.ConversionTaskNotFoundException;
import com.iedev.flowmanager.domain.model.ConversionStatus;
import com.iedev.flowmanager.domain.model.ConversionTask;
import com.iedev.flowmanager.domain.model.StorageObjectReference;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.nio.file.Path;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class DownloadConversionResultServiceTest {

    @Mock
    private ConversionTaskRepositoryPort conversionTaskRepositoryPort;

    @Mock
    private ObjectStoragePort objectStoragePort;

    private DownloadConversionResultService service;

    @BeforeEach
    void setUp() {
        service = new DownloadConversionResultService(
                conversionTaskRepositoryPort,
                objectStoragePort
        );
    }

    @Test
    void shouldDownloadCompletedConversionResult() {
        UUID fileId = UUID.randomUUID();
        Path destination = Path.of("target", "download", "result.pdf");

        StorageObjectReference resultObject = new StorageObjectReference(
                "converted",
                "results/" + fileId + "/result.pdf",
                "result.pdf"
        );

        ConversionTask task = org.mockito.Mockito.mock(ConversionTask.class);

        when(conversionTaskRepositoryPort.findById(fileId))
                .thenReturn(Optional.of(task));
        when(task.getStatus()).thenReturn(ConversionStatus.COMPLETED);
        when(task.getResultObject()).thenReturn(resultObject);

        String fileName = service.download(fileId, destination);

        assertEquals("result.pdf", fileName);

        verify(objectStoragePort).download(
                "converted",
                "results/" + fileId + "/result.pdf",
                destination
        );
    }

    @Test
    void shouldThrowExceptionWhenConversionTaskNotFound() {
        UUID fileId = UUID.randomUUID();
        Path destination = Path.of("target", "download", "result.pdf");

        when(conversionTaskRepositoryPort.findById(fileId))
                .thenReturn(Optional.empty());

        assertThrows(
                ConversionTaskNotFoundException.class,
                () -> service.download(fileId, destination)
        );

        verifyNoInteractions(objectStoragePort);
    }

    @Test
    void shouldThrowExceptionWhenConversionIsNotCompleted() {
        UUID fileId = UUID.randomUUID();
        Path destination = Path.of("target", "download", "result.pdf");

        ConversionTask task = org.mockito.Mockito.mock(ConversionTask.class);

        when(conversionTaskRepositoryPort.findById(fileId))
                .thenReturn(Optional.of(task));
        when(task.getStatus()).thenReturn(ConversionStatus.PROCESSING);

        assertThrows(
                ConversionResultNotAvailableException.class,
                () -> service.download(fileId, destination)
        );

        verifyNoInteractions(objectStoragePort);
    }

    @Test
    void shouldPropagateStorageDownloadException() {
        UUID fileId = UUID.randomUUID();
        Path destination = Path.of("target", "download", "result.pdf");

        StorageObjectReference resultObject = new StorageObjectReference(
                "converted",
                "results/" + fileId + "/result.pdf",
                "result.pdf"
        );

        ConversionTask task = org.mockito.Mockito.mock(ConversionTask.class);

        when(conversionTaskRepositoryPort.findById(fileId))
                .thenReturn(Optional.of(task));
        when(task.getStatus()).thenReturn(ConversionStatus.COMPLETED);
        when(task.getResultObject()).thenReturn(resultObject);

        org.mockito.Mockito.doThrow(new IllegalStateException("Storage download failed"))
                .when(objectStoragePort)
                .download(
                        "converted",
                        "results/" + fileId + "/result.pdf",
                        destination
                );

        assertThrows(
                IllegalStateException.class,
                () -> service.download(fileId, destination)
        );
    }
}