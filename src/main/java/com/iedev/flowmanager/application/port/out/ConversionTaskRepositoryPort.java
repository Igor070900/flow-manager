package com.iedev.flowmanager.application.port.out;

import com.iedev.flowmanager.domain.model.ConversionTask;

import java.util.Optional;
import java.util.UUID;

/**
 * Output port for persisting conversion tasks.
 */
public interface ConversionTaskRepositoryPort {

    /**
     * Saves a conversion task.
     *
     * @param task conversion task to save
     */
    void save(ConversionTask task);

    /**
     * Находит задачу конвертации по идентификатору исходного Kafka-события.
     *
     * @param requestEventId идентификатор события запроса на конвертацию
     * @return задача, если она найдена
     */
    Optional<ConversionTask> findByRequestEventId(UUID requestEventId);
}