package com.iedev.flowmanager.adapter.in.web.controller;

import com.iedev.flowmanager.adapter.in.web.dto.ConversionTaskStatusResponse;
import com.iedev.flowmanager.application.port.in.UploadFileCommand;
import com.iedev.flowmanager.application.port.in.UploadFileUseCase;
import com.iedev.flowmanager.application.port.in.GetConversionStatusUseCase;
import com.iedev.flowmanager.application.port.in.DownloadConversionResultUseCase;
import com.iedev.flowmanager.adapter.in.web.dto.UploadFileResponse;
import com.iedev.flowmanager.domain.exception.InvalidFileException;
import com.iedev.flowmanager.domain.model.ConversionStatus;
import com.iedev.flowmanager.domain.model.ConversionTask;
import com.iedev.flowmanager.domain.model.TaskError;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpHeaders;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.http.HttpStatus;
import org.springframework.web.servlet.mvc.method.annotation.StreamingResponseBody;
import org.springframework.http.MediaType;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class FileControllerTest {

    @Mock
    private UploadFileUseCase uploadFileUseCase;

    @Mock
    private GetConversionStatusUseCase getConversionStatusUseCase;

    @Mock
    private DownloadConversionResultUseCase downloadConversionResultUseCase;

    private FileController controller;

    @BeforeEach
    void setUp() {
        controller = new FileController(
                uploadFileUseCase,
                getConversionStatusUseCase,
                downloadConversionResultUseCase
        );
    }

    @Test
    void shouldUploadFileAndReturnAcceptedResponse() throws IOException {
        UUID fileId = UUID.randomUUID();
        byte[] content = "test content".getBytes();

        MockMultipartFile file = new MockMultipartFile(
                "file",
                "test.pdf",
                "application/pdf",
                content
        );

        when(uploadFileUseCase.upload(any(UploadFileCommand.class)))
                .thenReturn(fileId);

        var response = controller.upload(file);

        assertEquals(HttpStatus.ACCEPTED, response.getStatusCode());
        assertEquals(
                "/api/v1/files/" + fileId + "/status",
                response.getHeaders().getLocation().toString()
        );

        UploadFileResponse body = response.getBody();

        assertNotNull(body);
        assertEquals(fileId, body.fileId());
        assertEquals(ConversionStatus.PROCESSING, body.status());

        ArgumentCaptor<UploadFileCommand> captor =
                ArgumentCaptor.forClass(UploadFileCommand.class);

        verify(uploadFileUseCase).upload(captor.capture());

        UploadFileCommand command = captor.getValue();

        assertEquals("test.pdf", command.fileName());
        assertEquals(content.length, command.fileSize());
        assertNotNull(command.inputStream());
    }

    @Test
    void shouldRejectEmptyFile() {
        MockMultipartFile file = new MockMultipartFile(
                "file",
                "empty.pdf",
                "application/pdf",
                new byte[0]
        );

        assertThrows(
                InvalidFileException.class,
                () -> controller.upload(file)
        );

        verifyNoInteractions(uploadFileUseCase);
    }

    @Test
    void shouldPropagateUploadException() throws IOException {
        MockMultipartFile file = new MockMultipartFile(
                "file",
                "test.pdf",
                "application/pdf",
                "test content".getBytes()
        );

        when(uploadFileUseCase.upload(any(UploadFileCommand.class)))
                .thenThrow(new IllegalStateException("Upload failed"));

        assertThrows(
                IllegalStateException.class,
                () -> controller.upload(file)
        );
    }

    @Test
    void shouldReturnProcessingStatusWithoutError() {
        UUID fileId = UUID.randomUUID();
        Instant createdAt = Instant.parse("2026-12-21T10:00:00Z");

        ConversionTask task = mock(ConversionTask.class);

        when(getConversionStatusUseCase.getStatus(fileId)).thenReturn(task);
        when(task.getId()).thenReturn(fileId);
        when(task.getStatus()).thenReturn(ConversionStatus.PROCESSING);
        when(task.getCreatedAt()).thenReturn(createdAt);
        when(task.getCompletedAt()).thenReturn(null);
        when(task.getError()).thenReturn(null);

        var response = controller.getStatus(fileId);

        assertEquals(HttpStatus.OK, response.getStatusCode());

        ConversionTaskStatusResponse body = response.getBody();

        assertNotNull(body);
        assertEquals(fileId, body.fileId());
        assertEquals(ConversionStatus.PROCESSING, body.status());
        assertEquals(createdAt, body.createdAt());
        assertNull(body.completedAt());
        assertNull(body.error());

        verify(getConversionStatusUseCase).getStatus(fileId);
    }

    @Test
    void shouldReturnTimeoutErrorWithUserFriendlyMessage() {
        UUID fileId = UUID.randomUUID();
        TaskError error = new TaskError(
                "CONVERSION_TIMEOUT",
                "Technical timeout details"
        );

        ConversionTask task = mock(ConversionTask.class);

        when(getConversionStatusUseCase.getStatus(fileId)).thenReturn(task);
        when(task.getId()).thenReturn(fileId);
        when(task.getStatus()).thenReturn(ConversionStatus.FAILED);
        when(task.getError()).thenReturn(error);

        var response = controller.getStatus(fileId);

        assertEquals(HttpStatus.OK, response.getStatusCode());

        var body = response.getBody();

        assertNotNull(body);
        assertNotNull(body.error());
        assertEquals("CONVERSION_TIMEOUT", body.error().code());
        assertEquals(
                "Превышено время ожидания конвертации файла.",
                body.error().message()
        );
    }

    @Test
    void shouldReturnConversionFailedErrorWithUserFriendlyMessage() {
        UUID fileId = UUID.randomUUID();
        TaskError error = new TaskError(
                "CONVERSION_FAILED",
                "Technical conversion error"
        );

        ConversionTask task = mock(ConversionTask.class);

        when(getConversionStatusUseCase.getStatus(fileId)).thenReturn(task);
        when(task.getId()).thenReturn(fileId);
        when(task.getStatus()).thenReturn(ConversionStatus.FAILED);
        when(task.getError()).thenReturn(error);

        var response = controller.getStatus(fileId);

        assertEquals(HttpStatus.OK, response.getStatusCode());

        var body = response.getBody();

        assertNotNull(body);
        assertNotNull(body.error());
        assertEquals("CONVERSION_FAILED", body.error().code());
        assertEquals(
                "Не удалось сконвертировать файл.",
                body.error().message()
        );
    }

    @Test
    void shouldReturnGenericMessageForUnknownErrorCode() {
        UUID fileId = UUID.randomUUID();
        TaskError error = new TaskError(
                "UNKNOWN_ERROR",
                "Internal technical details"
        );

        ConversionTask task = mock(ConversionTask.class);

        when(getConversionStatusUseCase.getStatus(fileId)).thenReturn(task);
        when(task.getId()).thenReturn(fileId);
        when(task.getStatus()).thenReturn(ConversionStatus.FAILED);
        when(task.getError()).thenReturn(error);

        var response = controller.getStatus(fileId);

        assertEquals(HttpStatus.OK, response.getStatusCode());

        var body = response.getBody();

        assertNotNull(body);
        assertNotNull(body.error());
        assertEquals("UNKNOWN_ERROR", body.error().code());
        assertEquals(
                "При обработке файла произошла ошибка.",
                body.error().message()
        );
    }

    @Test
    void shouldDownloadConversionResultAndDeleteTemporaryFileAfterStreaming() throws IOException {
        UUID fileId = UUID.randomUUID();
        String fileName = "converted.pdf";
        String content = "converted file content";

        when(downloadConversionResultUseCase.download(eq(fileId), any(Path.class)))
                .thenAnswer(invocation -> {
                    Path destination = invocation.getArgument(1);
                    Files.writeString(destination, content);
                    return fileName;
                });

        var response = controller.download(fileId);

        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertEquals(
                MediaType.APPLICATION_OCTET_STREAM,
                response.getHeaders().getContentType()
        );
        assertEquals(
                content.getBytes().length,
                response.getHeaders().getContentLength()
        );

        String contentDisposition = response.getHeaders()
                .getFirst(HttpHeaders.CONTENT_DISPOSITION);

        assertNotNull(contentDisposition);
        assertTrue(contentDisposition.contains(fileName));

        ArgumentCaptor<Path> destinationCaptor =
                ArgumentCaptor.forClass(Path.class);

        verify(downloadConversionResultUseCase)
                .download(eq(fileId), destinationCaptor.capture());

        Path tempFile = destinationCaptor.getValue();

        assertTrue(Files.exists(tempFile));

        StreamingResponseBody responseBody = response.getBody();
        assertNotNull(responseBody);

        ByteArrayOutputStream outputStream = new ByteArrayOutputStream();
        responseBody.writeTo(outputStream);

        assertEquals(content, outputStream.toString());

        assertFalse(Files.exists(tempFile));
    }

    @Test
    void shouldDeleteTemporaryFileWhenDownloadFails() throws IOException {
        UUID fileId = UUID.randomUUID();

        when(downloadConversionResultUseCase.download(eq(fileId), any(Path.class)))
                .thenAnswer(invocation -> {
                    Path destination = invocation.getArgument(1);
                    Files.writeString(destination, "partial content");

                    throw new IllegalStateException("Download failed");
                });

        assertThrows(
                IllegalStateException.class,
                () -> controller.download(fileId)
        );

        ArgumentCaptor<Path> destinationCaptor =
                ArgumentCaptor.forClass(Path.class);

        verify(downloadConversionResultUseCase)
                .download(eq(fileId), destinationCaptor.capture());

        assertFalse(Files.exists(destinationCaptor.getValue()));
    }
}