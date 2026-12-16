package com.iedev.flowmanager.adapter.in.kafka;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.iedev.flowmanager.application.event.ConversionResultEvent;
import com.iedev.flowmanager.application.port.in.ProcessConversionResultUseCase;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.support.Acknowledgment;
import org.springframework.stereotype.Component;

import java.io.IOException;

/**
 * Получает результаты конвертации из Kafka и передаёт их на обработку.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ConversionResultKafkaListener {

    private final ObjectMapper objectMapper;
    private final ProcessConversionResultUseCase processConversionResultUseCase;

    /**
     * Обрабатывает результат конвертации из Kafka.
     *
     * @param payload JSON-содержимое Kafka-сообщения
     * @param acknowledgment механизм подтверждения Kafka offset
     * @throws IOException если не удалось десериализовать сообщение
     */
    @KafkaListener(
            topics = "${conversion.result-topic}",
            groupId = "${spring.kafka.consumer.group-id}"
    )
    public void listen(String payload, Acknowledgment acknowledgment) throws IOException {
        var event = objectMapper.readValue(payload, ConversionResultEvent.class);

        processConversionResultUseCase.process(event, payload);

        acknowledgment.acknowledge();

        log.debug("Conversion result processed: eventId={}", event.eventId());
    }
}