package com.iedev.flowmanager.application.service;

import com.iedev.flowmanager.application.port.in.DownloadConversionResultUseCase;
import com.iedev.flowmanager.application.port.out.ConversionTaskRepositoryPort;
import com.iedev.flowmanager.application.port.out.ObjectStoragePort;
import com.iedev.flowmanager.domain.exception.ConversionResultNotAvailableException;
import com.iedev.flowmanager.domain.exception.ConversionTaskNotFoundException;
import com.iedev.flowmanager.domain.model.ConversionStatus;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.nio.file.Path;
import java.util.UUID;

/**
 * Сервис скачивания результата конвертации из объектного хранилища.
 */
@Service
@RequiredArgsConstructor
public class DownloadConversionResultService implements DownloadConversionResultUseCase {

    private final ConversionTaskRepositoryPort conversionTaskRepositoryPort;
    private final ObjectStoragePort objectStoragePort;

    /**
     * {@inheritDoc}
     */
    @Override
    public String download(UUID fileId, Path destination) {
        var task = conversionTaskRepositoryPort.findById(fileId)
                .orElseThrow(() -> new ConversionTaskNotFoundException(
                        "Conversion task not found: " + fileId
                ));

        if (task.getStatus() != ConversionStatus.COMPLETED) {
            throw new ConversionResultNotAvailableException(
                    "Conversion result is not available for task: " + fileId
            );
        }

        var resultObject = task.getResultObject();

        objectStoragePort.download(
                resultObject.bucket(),
                resultObject.objectKey(),
                destination
        );

        return resultObject.fileName();
    }
}