package com.iedev.flowmanager.adapter.in.web.dto;

import com.iedev.flowmanager.domain.model.ConversionStatus;
import java.util.UUID;

public record UploadFileResponse(
        UUID fileId,
        ConversionStatus status
) {}