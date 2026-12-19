package com.iedev.flowmanager.adapter.in.web.controller;

import com.iedev.flowmanager.adapter.in.web.dto.ConversionTaskStatusResponse;
import com.iedev.flowmanager.adapter.in.web.dto.UploadFileResponse;
import com.iedev.flowmanager.application.port.in.DownloadConversionResultUseCase;
import com.iedev.flowmanager.application.port.in.GetConversionStatusUseCase;
import com.iedev.flowmanager.application.port.in.UploadFileCommand;
import com.iedev.flowmanager.application.port.in.UploadFileUseCase;
import com.iedev.flowmanager.domain.exception.InvalidFileException;
import com.iedev.flowmanager.domain.model.ConversionStatus;
import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;

import com.iedev.flowmanager.domain.model.TaskError;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.method.annotation.StreamingResponseBody;

@RestController
@RequestMapping("/api/v1/files")
@RequiredArgsConstructor
public class FileController {

    private final UploadFileUseCase uploadFileUseCase;
    private final GetConversionStatusUseCase getConversionStatusUseCase;
    private final DownloadConversionResultUseCase downloadConversionResultUseCase;

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<UploadFileResponse> upload(@RequestParam("file") MultipartFile file) throws IOException {
        if (file.isEmpty()) {
            throw new InvalidFileException("File must not be empty");
        }

        try (var inputStream = file.getInputStream()) {
            var command = new UploadFileCommand(
                    file.getOriginalFilename(),
                    file.getSize(),
                    inputStream
            );

            UUID fileId = uploadFileUseCase.upload(command);
            URI location = URI.create("/api/v1/files/" + fileId + "/status");
            var response = new UploadFileResponse(fileId, ConversionStatus.PROCESSING);

            return ResponseEntity.accepted()
                    .location(location)
                    .body(response);
        }
    }

    @GetMapping("/{fileId}/status")
    public ResponseEntity<ConversionTaskStatusResponse> getStatus(@PathVariable UUID fileId) {
        var task = getConversionStatusUseCase.getStatus(fileId);

        var response = new ConversionTaskStatusResponse(
                task.getId(),
                task.getStatus(),
                task.getCreatedAt(),
                task.getCompletedAt(),
                toErrorResponse(task.getError())
        );

        return ResponseEntity.ok(response);
    }

    @GetMapping("/{fileId}/download")
    public ResponseEntity<StreamingResponseBody> download(@PathVariable UUID fileId) throws IOException {
        Path tempFile = Path.of(
                System.getProperty("java.io.tmpdir"),
                "flow-manager-" + UUID.randomUUID() + ".tmp"
        );

        String fileName;
        try {
            fileName = downloadConversionResultUseCase.download(fileId, tempFile);
        } catch (RuntimeException | Error exception) {
            Files.deleteIfExists(tempFile);
            throw exception;
        }

        StreamingResponseBody responseBody = outputStream -> {
            try {
                Files.copy(tempFile, outputStream);
            } finally {
                Files.deleteIfExists(tempFile);
            }
        };

        return ResponseEntity.ok()
                .header(
                        HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment()
                                .filename(fileName, StandardCharsets.UTF_8)
                                .build()
                                .toString()
                )
                .contentType(MediaType.APPLICATION_OCTET_STREAM)
                .contentLength(Files.size(tempFile))
                .body(responseBody);
    }

    /**
     * Преобразует внутреннюю ошибку в безопасное публичное представление.
     *
     * Техническое сообщение PDF Toolkit не передаётся клиенту.
     */
    private ConversionTaskStatusResponse.ErrorResponse toErrorResponse(TaskError error) {
        if (error == null) {
            return null;
        }

        String message = switch (error.code()) {
            case "CONVERSION_TIMEOUT" ->
                    "Превышено время ожидания конвертации файла.";
            case "CONVERSION_FAILED" ->
                    "Не удалось сконвертировать файл.";
            default ->
                    "При обработке файла произошла ошибка.";
        };

        return new ConversionTaskStatusResponse.ErrorResponse(
                error.code(),
                message
        );
    }
}