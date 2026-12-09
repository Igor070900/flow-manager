package com.iedev.flowmanager.application.port.in;

import java.util.UUID;

public interface UploadFileUseCase {

    UUID upload(UploadFileCommand command);
}
