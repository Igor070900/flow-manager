package com.iedev.flowmanager.application.port.in;

import java.io.InputStream;

/**
 * Command containing the data required to upload a file.
 *
 * @param fileName original file name
 * @param fileSize declared file size in bytes
 * @param inputStream file content stream
 */
public record UploadFileCommand(
        String fileName,
        long fileSize,
        InputStream inputStream
) {
}