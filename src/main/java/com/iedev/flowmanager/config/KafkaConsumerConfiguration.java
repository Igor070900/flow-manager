package com.iedev.flowmanager.config;

import org.apache.kafka.common.TopicPartition;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.listener.DeadLetterPublishingRecoverer;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.util.backoff.FixedBackOff;

/**
 * Конфигурация обработки ошибок Kafka Consumer.
 */
@Configuration
public class KafkaConsumerConfiguration {

    /**
     * Создаёт обработчик ошибок с повторными попытками и отправкой
     * необработанных сообщений в Dead Letter Topic.
     * Ошибка публикации в DLT не должна считаться успешным восстановлением.
     * 3 повторные попытки с интервалом 1 секунда после первоначальной обработки.
     * После успешной публикации в DLT фиксируем исходный offset.
     *
     * @param kafkaTemplate шаблон для публикации Kafka-сообщений
     * @param dltTopic название Dead Letter Topic
     * @return настроенный обработчик ошибок
     */
    @Bean
    public DefaultErrorHandler kafkaErrorHandler(
            KafkaTemplate<String, String> kafkaTemplate,
            ConversionProperties conversionProperties
    ) {
        var recoverer = new DeadLetterPublishingRecoverer(
                kafkaTemplate,
                (record, exception) ->
                        new TopicPartition(conversionProperties.dltTopic(), record.partition())
        );

        recoverer.setFailIfSendResultIsError(true);

        var errorHandler = new DefaultErrorHandler(
                recoverer,
                new FixedBackOff(1_000L, 3L)
        );

        errorHandler.setCommitRecovered(true);

        return errorHandler;
    }
}