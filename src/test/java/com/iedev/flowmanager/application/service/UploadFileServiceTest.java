package com.iedev.flowmanager.application.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.iedev.flowmanager.application.port.in.UploadFileCommand;
import com.iedev.flowmanager.application.port.out.ObjectStoragePort;
import com.iedev.flowmanager.config.ConversionProperties;
import com.iedev.flowmanager.config.StorageProperties;
import com.iedev.flowmanager.domain.exception.InvalidFileException;
import com.iedev.flowmanager.domain.model.ConversionTask;
import com.iedev.flowmanager.domain.model.OutboxEvent;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.io.ByteArrayInputStream;
import java.nio.file.Path;
import java.time.Duration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;

@ExtendWith(MockitoExtension.class)
class UploadFileServiceTest {

    @Mock
    private ObjectStoragePort objectStoragePort;

    @Mock
    private PersistConversionTaskService persistConversionTaskService;

    private UploadFileService uploadFileService;

    @BeforeEach
    void setUp() {
        var storageProperties = new StorageProperties("uploads");

        var conversionProperties = new ConversionProperties(
                Duration.ofDays(7),
                Duration.ofMinutes(60),
                Duration.ofMinutes(1),
                50,
                Duration.ofMinutes(5),
                50,
                "to-convert",
                "converted",
                "converted-dlt"
        );

        uploadFileService = new UploadFileService(
                objectStoragePort,
                persistConversionTaskService,
                storageProperties,
                conversionProperties,
                new ObjectMapper()
        );
    }

    @Test
    void upload_shouldUploadFileAndPersistTaskAndOutboxEvent() {
        byte[] content = "test pdf content".getBytes();
        var command = new UploadFileCommand(
                "test.pdf",
                content.length,
                new ByteArrayInputStream(content)
        );

        var fileId = uploadFileService.upload(command);

        assertNotNull(fileId);

        verify(objectStoragePort).upload(
                eq("uploads"),
                eq("source/" + fileId),
                any(Path.class)
        );

        verify(persistConversionTaskService).save(
                any(ConversionTask.class),
                any(OutboxEvent.class)
        );

        verifyNoMoreInteractions(objectStoragePort, persistConversionTaskService);
    }

    @Test
    void upload_shouldThrowInvalidFileExceptionWhenFileIsEmpty() {
        var command = new UploadFileCommand(
                "empty.pdf",
                0,
                new ByteArrayInputStream(new byte[0])
        );

        assertThrows(
                InvalidFileException.class,
                () -> uploadFileService.upload(command)
        );

        verifyNoInteractions(objectStoragePort, persistConversionTaskService);
    }

    @Test
    void upload_shouldThrowInvalidFileExceptionWhenFileSizeDoesNotMatch() {
        byte[] content = "test content".getBytes();

        var command = new UploadFileCommand(
                "test.pdf",
                content.length + 10L,
                new ByteArrayInputStream(content)
        );

        assertThrows(
                InvalidFileException.class,
                () -> uploadFileService.upload(command)
        );

        verifyNoInteractions(objectStoragePort, persistConversionTaskService);
    }

    @Test
    void upload_shouldThrowIllegalStateExceptionWhenStorageUploadFails() {
        byte[] content = "test content".getBytes();

        var command = new UploadFileCommand(
                "test.pdf",
                content.length,
                new ByteArrayInputStream(content)
        );

        doThrow(new RuntimeException("S3 upload failed"))
                .when(objectStoragePort)
                .upload(eq("uploads"), anyString(), any(Path.class));

        var exception = assertThrows(
                IllegalStateException.class,
                () -> uploadFileService.upload(command)
        );

        assertEquals("Failed to upload file", exception.getMessage());

        verify(objectStoragePort).upload(
                eq("uploads"),
                anyString(),
                any(Path.class)
        );

        verify(objectStoragePort, never()).delete(anyString(), anyString());
        verifyNoInteractions(persistConversionTaskService);
    }

    @Test
    void upload_shouldDeleteUploadedObjectWhenPersistenceFails() {
        byte[] content = "test content".getBytes();

        var command = new UploadFileCommand(
                "test.pdf",
                content.length,
                new ByteArrayInputStream(content)
        );

        doThrow(new RuntimeException("Database error"))
                .when(persistConversionTaskService)
                .save(any(ConversionTask.class), any(OutboxEvent.class));

        var exception = assertThrows(
                IllegalStateException.class,
                () -> uploadFileService.upload(command)
        );

        assertEquals("Failed to upload file", exception.getMessage());
        assertInstanceOf(RuntimeException.class, exception.getCause());
        assertEquals("Database error", exception.getCause().getMessage());

        verify(objectStoragePort).upload(
                eq("uploads"),
                anyString(),
                any(Path.class)
        );

        verify(objectStoragePort).delete(eq("uploads"), anyString());
    }

    @Test
    void upload_shouldPreserveOriginalExceptionWhenCleanupFails() {
        byte[] content = "test content".getBytes();

        var command = new UploadFileCommand(
                "test.pdf",
                content.length,
                new ByteArrayInputStream(content)
        );

        var persistenceException = new RuntimeException("Database error");
        var cleanupException = new RuntimeException("S3 delete failed");

        doThrow(persistenceException)
                .when(persistConversionTaskService)
                .save(any(ConversionTask.class), any(OutboxEvent.class));

        doThrow(cleanupException)
                .when(objectStoragePort)
                .delete(eq("uploads"), anyString());

        var exception = assertThrows(
                IllegalStateException.class,
                () -> uploadFileService.upload(command)
        );

        assertSame(persistenceException, exception.getCause());
        assertEquals(1, persistenceException.getSuppressed().length);
        assertSame(cleanupException, persistenceException.getSuppressed()[0]);

        verify(objectStoragePort).upload(
                eq("uploads"),
                anyString(),
                any(Path.class)
        );

        verify(objectStoragePort).delete(eq("uploads"), anyString());
    }
}