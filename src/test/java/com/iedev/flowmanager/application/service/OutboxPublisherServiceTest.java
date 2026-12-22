package com.iedev.flowmanager.application.service;

import com.iedev.flowmanager.application.model.ReservedOutboxEvent;
import com.iedev.flowmanager.application.port.out.MessagePublisherPort;
import com.iedev.flowmanager.application.port.out.OutboxEventRepositoryPort;
import com.iedev.flowmanager.config.OutboxProperties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class OutboxPublisherServiceTest {

    @Mock
    private OutboxEventRepositoryPort outboxEventRepository;

    @Mock
    private MessagePublisherPort messagePublisher;

    @Mock
    private OutboxRetryPolicy retryPolicy;

    @Mock
    private MarkConversionRequestPublishedService markConversionRequestPublishedService;

    private OutboxPublisherService outboxPublisherService;

    @BeforeEach
    void setUp() {
        OutboxProperties properties = new OutboxProperties(
                50,
                Duration.ofSeconds(1),
                Duration.ofMinutes(6),
                Duration.ofSeconds(5),
                Duration.ofSeconds(1),
                Duration.ofMinutes(5),
                0.1
        );

        outboxPublisherService = new OutboxPublisherService(
                outboxEventRepository,
                messagePublisher,
                retryPolicy,
                properties,
                markConversionRequestPublishedService
        );
    }

    @Test
    void shouldDoNothingWhenNoPendingEvents() {
        when(outboxEventRepository.reservePending(
                any(Instant.class),
                any(Instant.class),
                eq(50)
        )).thenReturn(List.of());

        outboxPublisherService.publishPendingEvents();

        verifyNoInteractions(messagePublisher);
        verifyNoInteractions(markConversionRequestPublishedService);
        verifyNoInteractions(retryPolicy);
    }

    @Test
    void shouldPublishEventAndMarkItAsPublished() {
        ReservedOutboxEvent event = createEvent(0);

        when(outboxEventRepository.reservePending(
                any(Instant.class),
                any(Instant.class),
                eq(50)
        )).thenReturn(List.of(event));

        when(messagePublisher.publish(event.topic(), event.payload()))
                .thenReturn(CompletableFuture.completedFuture(null));

        when(markConversionRequestPublishedService.markPublished(
                eq(event.id()),
                eq(event.aggregateId()),
                eq(event.lockToken()),
                any(Instant.class)
        )).thenReturn(true);

        outboxPublisherService.publishPendingEvents();

        verify(messagePublisher).publish(event.topic(), event.payload());

        verify(markConversionRequestPublishedService).markPublished(
                eq(event.id()),
                eq(event.aggregateId()),
                eq(event.lockToken()),
                any(Instant.class)
        );

        verify(outboxEventRepository, never()).markFailed(
                any(), any(), any(), anyString()
        );
    }

    @Test
    void shouldMarkEventAsFailedWhenPublishingFails() {
        ReservedOutboxEvent event = createEvent(2);
        Duration retryDelay = Duration.ofSeconds(10);

        when(outboxEventRepository.reservePending(
                any(Instant.class),
                any(Instant.class),
                eq(50)
        )).thenReturn(List.of(event));

        when(messagePublisher.publish(event.topic(), event.payload()))
                .thenReturn(CompletableFuture.failedFuture(
                        new IllegalStateException("Broker unavailable")
                ));

        when(retryPolicy.calculateDelay(3)).thenReturn(retryDelay);
        when(outboxEventRepository.markFailed(
                eq(event.id()),
                eq(event.lockToken()),
                any(Instant.class),
                eq("Broker unavailable")
        )).thenReturn(true);

        Instant before = Instant.now();

        outboxPublisherService.publishPendingEvents();

        Instant after = Instant.now();

        verify(retryPolicy).calculateDelay(3);

        verify(outboxEventRepository).markFailed(
                eq(event.id()),
                eq(event.lockToken()),
                argThat(nextAttemptAt ->
                        !nextAttemptAt.isBefore(before.plus(retryDelay))
                        && !nextAttemptAt.isAfter(after.plus(retryDelay))
                ),
                eq("Broker unavailable")
        );

        verifyNoInteractions(markConversionRequestPublishedService);
    }

    @Test
    void shouldContinueProcessingNextEventWhenPublishingFails() {
        ReservedOutboxEvent failedEvent = createEvent(0);
        ReservedOutboxEvent successfulEvent = createEvent(0);

        when(outboxEventRepository.reservePending(
                any(Instant.class),
                any(Instant.class),
                eq(50)
        )).thenReturn(List.of(failedEvent, successfulEvent));

        when(messagePublisher.publish(failedEvent.topic(), failedEvent.payload()))
                .thenReturn(CompletableFuture.failedFuture(
                        new IllegalStateException("Broker unavailable")
                ));

        when(messagePublisher.publish(successfulEvent.topic(), successfulEvent.payload()))
                .thenReturn(CompletableFuture.completedFuture(null));

        when(retryPolicy.calculateDelay(1))
                .thenReturn(Duration.ofSeconds(5));

        when(outboxEventRepository.markFailed(
                eq(failedEvent.id()),
                eq(failedEvent.lockToken()),
                any(Instant.class),
                anyString()
        )).thenReturn(true);

        when(markConversionRequestPublishedService.markPublished(
                eq(successfulEvent.id()),
                eq(successfulEvent.aggregateId()),
                eq(successfulEvent.lockToken()),
                any(Instant.class)
        )).thenReturn(true);

        outboxPublisherService.publishPendingEvents();

        verify(messagePublisher).publish(
                failedEvent.topic(),
                failedEvent.payload()
        );

        verify(messagePublisher).publish(
                successfulEvent.topic(),
                successfulEvent.payload()
        );

        verify(outboxEventRepository).markFailed(
                eq(failedEvent.id()),
                eq(failedEvent.lockToken()),
                any(Instant.class),
                anyString()
        );

        verify(markConversionRequestPublishedService).markPublished(
                eq(successfulEvent.id()),
                eq(successfulEvent.aggregateId()),
                eq(successfulEvent.lockToken()),
                any(Instant.class)
        );
    }

    @Test
    void shouldNotUpdateEventWhenFailedReservationIsNoLongerValid() {
        ReservedOutboxEvent event = createEvent(0);

        when(outboxEventRepository.reservePending(
                any(Instant.class),
                any(Instant.class),
                eq(50)
        )).thenReturn(List.of(event));

        when(messagePublisher.publish(event.topic(), event.payload()))
                .thenReturn(CompletableFuture.failedFuture(
                        new IllegalStateException("Broker unavailable")
                ));

        when(retryPolicy.calculateDelay(1))
                .thenReturn(Duration.ofSeconds(5));

        when(outboxEventRepository.markFailed(
                eq(event.id()),
                eq(event.lockToken()),
                any(Instant.class),
                anyString()
        )).thenReturn(false);

        outboxPublisherService.publishPendingEvents();

        verify(outboxEventRepository).markFailed(
                eq(event.id()),
                eq(event.lockToken()),
                any(Instant.class),
                anyString()
        );

        verifyNoInteractions(markConversionRequestPublishedService);
    }

    @Test
    void shouldNotTreatEventAsMarkedWhenPublishedReservationIsNoLongerValid() {
        ReservedOutboxEvent event = createEvent(0);

        when(outboxEventRepository.reservePending(
                any(Instant.class),
                any(Instant.class),
                eq(50)
        )).thenReturn(List.of(event));

        when(messagePublisher.publish(event.topic(), event.payload()))
                .thenReturn(CompletableFuture.completedFuture(null));

        when(markConversionRequestPublishedService.markPublished(
                eq(event.id()),
                eq(event.aggregateId()),
                eq(event.lockToken()),
                any(Instant.class)
        )).thenReturn(false);

        outboxPublisherService.publishPendingEvents();

        verify(messagePublisher).publish(event.topic(), event.payload());

        verify(markConversionRequestPublishedService).markPublished(
                eq(event.id()),
                eq(event.aggregateId()),
                eq(event.lockToken()),
                any(Instant.class)
        );

        verify(outboxEventRepository, never()).markFailed(
                any(), any(), any(), anyString()
        );
    }

    @Test
    void shouldContinueProcessingWhenFailedEventUpdateThrowsException() {
        ReservedOutboxEvent failedEvent = createEvent(0);
        ReservedOutboxEvent successfulEvent = createEvent(0);

        when(outboxEventRepository.reservePending(
                any(Instant.class),
                any(Instant.class),
                eq(50)
        )).thenReturn(List.of(failedEvent, successfulEvent));

        when(messagePublisher.publish(failedEvent.topic(), failedEvent.payload()))
                .thenReturn(CompletableFuture.failedFuture(
                        new IllegalStateException("Broker unavailable")
                ));

        when(messagePublisher.publish(successfulEvent.topic(), successfulEvent.payload()))
                .thenReturn(CompletableFuture.completedFuture(null));

        when(retryPolicy.calculateDelay(1))
                .thenReturn(Duration.ofSeconds(5));

        when(outboxEventRepository.markFailed(
                eq(failedEvent.id()),
                eq(failedEvent.lockToken()),
                any(Instant.class),
                anyString()
        )).thenThrow(new IllegalStateException("Database unavailable"));

        when(markConversionRequestPublishedService.markPublished(
                eq(successfulEvent.id()),
                eq(successfulEvent.aggregateId()),
                eq(successfulEvent.lockToken()),
                any(Instant.class)
        )).thenReturn(true);

        outboxPublisherService.publishPendingEvents();

        verify(messagePublisher).publish(
                failedEvent.topic(),
                failedEvent.payload()
        );

        verify(messagePublisher).publish(
                successfulEvent.topic(),
                successfulEvent.payload()
        );

        verify(markConversionRequestPublishedService).markPublished(
                eq(successfulEvent.id()),
                eq(successfulEvent.aggregateId()),
                eq(successfulEvent.lockToken()),
                any(Instant.class)
        );
    }

    private ReservedOutboxEvent createEvent(int attempts) {
        UUID eventId = UUID.randomUUID();

        return new ReservedOutboxEvent(
                eventId,
                UUID.randomUUID(),
                "to-convert",
                "{\"eventId\":\"" + eventId + "\"}",
                UUID.randomUUID(),
                attempts
        );
    }
}