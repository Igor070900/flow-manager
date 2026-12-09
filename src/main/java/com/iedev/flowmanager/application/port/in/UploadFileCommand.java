package com.iedev.flowmanager.application.port.in;

import java.io.InputStream;

public record UploadFileCommand(
        String fileName,
        long fileSize,
        InputStream inputStream
) {
}