package com.iedev.flowmanager.application.service;

import com.iedev.flowmanager.application.port.in.GetConversionStatusUseCase;
import com.iedev.flowmanager.application.port.out.ConversionTaskRepositoryPort;
import com.iedev.flowmanager.domain.exception.ConversionTaskNotFoundException;
import com.iedev.flowmanager.domain.model.ConversionTask;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.UUID;

/**
 * Сервис получения текущего статуса задачи конвертации.
 */
@Service
@RequiredArgsConstructor
public class GetConversionStatusService implements GetConversionStatusUseCase {

    private final ConversionTaskRepositoryPort conversionTaskRepositoryPort;

    /**
     * {@inheritDoc}
     */
    @Override
    public ConversionTask getStatus(UUID fileId) {
        return conversionTaskRepositoryPort.findById(fileId)
                .orElseThrow(() -> new ConversionTaskNotFoundException(
                        "Conversion task not found: " + fileId
                ));
    }
}