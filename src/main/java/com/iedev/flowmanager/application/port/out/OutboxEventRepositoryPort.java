package com.iedev.flowmanager.application.port.out;

import com.iedev.flowmanager.application.model.ReservedOutboxEvent;
import com.iedev.flowmanager.domain.model.OutboxEvent;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Output port for persisting events in the Outbox.
 */
public interface OutboxEventRepositoryPort {

    /**
     * Saves an event waiting to be published.
     *
     * @param event event to persist
     */
    void save(OutboxEvent event);

    /**
     * Reserves pending Outbox events for publication.
     *
     * @param now the current time used to check {@code next_attempt_at}
     * @param lockedUntil the reservation expiration time
     * @param batchSize the maximum number of events to reserve
     * @return the list of reserved events
     */
    List<ReservedOutboxEvent> reservePending(
            Instant now,
            Instant lockedUntil,
            int batchSize
    );

    /**
     * Marks an Outbox event as successfully published.
     *
     * @param eventId the Outbox event identifier
     * @param lockToken the token of the current reservation
     * @param publishedAt the publication timestamp
     * @return {@code true} if the event was updated, {@code false} if the reservation is no longer valid
     */
    boolean markPublished(
            UUID eventId,
            UUID lockToken,
            Instant publishedAt
    );

    /**
     * Marks an Outbox event as failed and schedules the next publication attempt.
     *
     * @param eventId the Outbox event identifier
     * @param lockToken the token of the current reservation
     * @param nextAttemptAt the timestamp of the next publication attempt
     * @param error the error description
     * @return {@code true} if the event was updated, {@code false} if the reservation is no longer valid
     */
    boolean markFailed(
            UUID eventId,
            UUID lockToken,
            Instant nextAttemptAt,
            String error
    );
}