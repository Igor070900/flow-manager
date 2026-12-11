package com.iedev.flowmanager.adapter.out.kafka;

import com.iedev.flowmanager.application.port.out.MessagePublisherPort;
import lombok.RequiredArgsConstructor;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;

import java.util.concurrent.CompletableFuture;

/**
 * Kafka implementation of the message publisher port.
 */
@Component
@RequiredArgsConstructor
public class KafkaMessagePublisherAdapter implements MessagePublisherPort {

    private final KafkaTemplate<String, String> kafkaTemplate;

    @Override
    public CompletableFuture<Void> publish(String topic, String payload) {
        return kafkaTemplate.send(topic, payload)
                .thenApply(result -> null);
    }
}