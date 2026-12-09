package com.iedev.flowmanager.application.port.in;

import java.util.UUID;

/**
 * Use case for uploading a file and creating a conversion task.
 */
public interface UploadFileUseCase {

    /**
     * Uploads a file and returns the identifier of the created conversion task.
     *
     * @param command upload parameters
     * @return identifier of the created conversion task
     */
    UUID upload(UploadFileCommand command);
}
