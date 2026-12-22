package com.iedev.flowmanager.application.port.in;

import com.iedev.flowmanager.domain.exception.ConversionTaskNotFoundException;
import com.iedev.flowmanager.domain.model.ConversionTask;
import java.util.UUID;

/**
 * Сценарий получения текущего статуса задачи конвертации.
 */
public interface GetConversionStatusUseCase {

    /**
     * Получает задачу конвертации по её идентификатору.
     *
     * @param fileId идентификатор файла
     * @return задача конвертации
     * @throws ConversionTaskNotFoundException если задача не найдена
     */
    ConversionTask getStatus(UUID fileId);
}