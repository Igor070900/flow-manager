package com.iedev.flowmanager.application.port.out;

import com.iedev.flowmanager.domain.model.ConversionTask;

import java.util.Optional;
import java.util.UUID;

/**
 * Исходящий порт для сохранения и поиска задач конвертации.
 */
public interface ConversionTaskRepositoryPort {

    /**
     * Сохраняет задачу конвертации.
     *
     * @param task задача конвертации для сохранения
     */
    void save(ConversionTask task);

    /**
     * Находит задачу конвертации по идентификатору исходного Kafka-события.
     *
     * @param requestEventId идентификатор события запроса на конвертацию
     * @return задача, если она найдена
     */
    Optional<ConversionTask> findByRequestEventId(UUID requestEventId);

    /**
     * Находит задачу конвертации по её идентификатору.
     *
     * @param id идентификатор задачи
     * @return задача конвертации, если она найдена
     */
    Optional<ConversionTask> findById(UUID id);

    /**
     * Находит задачу конвертации по идентификатору с блокировкой строки для обновления.
     *
     * @param id идентификатор задачи конвертации
     * @return Optional с найденной задачей или пустой Optional, если задача не найдена
     */
    Optional<ConversionTask> findByIdForUpdate(UUID id);
}