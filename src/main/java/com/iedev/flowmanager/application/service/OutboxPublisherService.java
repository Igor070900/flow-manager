package com.iedev.flowmanager.application.service;

import com.iedev.flowmanager.application.model.ReservedOutboxEvent;
import com.iedev.flowmanager.application.port.out.MessagePublisherPort;
import com.iedev.flowmanager.application.port.out.OutboxEventRepositoryPort;
import com.iedev.flowmanager.config.OutboxProperties;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.List;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

@Slf4j
@Service
@RequiredArgsConstructor
public class OutboxPublisherService {

    private final OutboxEventRepositoryPort outboxEventRepository;
    private final MessagePublisherPort messagePublisher;
    private final OutboxRetryPolicy retryPolicy;
    private final OutboxProperties properties;
    private final MarkConversionRequestPublishedService markConversionRequestPublishedService;

    @Scheduled(fixedDelayString = "${outbox.poll-interval:1s}")
    public void publishPendingEvents() {
        Instant now = Instant.now();

        List<ReservedOutboxEvent> events = outboxEventRepository.reservePending(
                now,
                now.plus(properties.reservationDuration()),
                properties.batchSize()
        );

        for (ReservedOutboxEvent event : events) {
            try {
                publish(event);
            } catch (Exception exception) {
                log.error("Unexpected error while processing outbox event {}", event.id(), exception);
            }
        }
    }

    private void publish(ReservedOutboxEvent event) {
        try {
            messagePublisher.publish(event.topic(), event.payload())
                    .get(properties.sendTimeout().toMillis(), TimeUnit.MILLISECONDS);
        } catch (Exception exception) {
            Instant nextAttemptAt = Instant.now().plus(
                    retryPolicy.calculateDelay(event.attempts() + 1)
            );

            String error = getErrorMessage(exception);

            boolean markedFailed = outboxEventRepository.markFailed(
                    event.id(),
                    event.lockToken(),
                    nextAttemptAt,
                    error
            );

            if (markedFailed) {
                log.warn("Failed to publish outbox event {}. Next attempt at {}",
                        event.id(), nextAttemptAt, exception);
            } else {
                log.warn("Could not update failed outbox event {} because its reservation is no longer valid",
                        event.id());
            }

            return;
        }

        boolean published = markConversionRequestPublishedService.markPublished(
                event.id(),
                event.aggregateId(),
                event.lockToken(),
                Instant.now()
        );

        if (!published) {
            log.warn("Outbox event {} was published but its reservation is no longer valid",
                    event.id());
        }
    }

    private String getErrorMessage(Exception exception) {
        Throwable cause = exception;

        while ((cause instanceof ExecutionException || cause instanceof CompletionException
                || cause instanceof TimeoutException) && cause.getCause() != null) {
            cause = cause.getCause();
        }

        String message = cause.getMessage();
        return message != null ? message : cause.getClass().getSimpleName();
    }

}