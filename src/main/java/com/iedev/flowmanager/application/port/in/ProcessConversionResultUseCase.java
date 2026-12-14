package com.iedev.flowmanager.application.port.in;

import com.iedev.flowmanager.application.event.ConversionResultEvent;

/**
 * Определяет сценарий обработки результата конвертации.
 */
public interface ProcessConversionResultUseCase {

    /**
     * Обрабатывает результат конвертации, полученный из PDF Toolkit.
     *
     * @param event событие с результатом конвертации
     * @param payload исходное содержимое Kafka-сообщения
     */
    void process(ConversionResultEvent event, String payload);
}