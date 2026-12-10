package com.iedev.flowmanager.adapter.in.web.controller;

import com.iedev.flowmanager.adapter.in.web.dto.UploadFileResponse;
import com.iedev.flowmanager.application.port.in.UploadFileCommand;
import com.iedev.flowmanager.application.port.in.UploadFileUseCase;
import com.iedev.flowmanager.domain.exception.InvalidFileException;
import com.iedev.flowmanager.domain.model.ConversionStatus;
import java.io.IOException;
import java.net.URI;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/v1/files")
@RequiredArgsConstructor
public class FileController {

    private final UploadFileUseCase uploadFileUseCase;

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
}