package com.iedev.flowmanager.adapter.out.persistence.repository;

import com.iedev.flowmanager.adapter.out.persistence.entity.InboxEventEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.UUID;

public interface InboxEventJpaRepository extends JpaRepository<InboxEventEntity, UUID> {

    /**
     * Атомарно сохраняет Inbox-событие, если событие с таким eventId ещё не существует.
     *
     * @return было ли сохранено событие: 1 — событие сохранено, 0 — дубликат
     */
    @Modifying
    @Query(value = """
            INSERT INTO inbox_events (
                event_id,
                correlation_id,
                payload,
                processing_status,
                received_at
            )
            VALUES (
                :eventId,
                :correlationId,
                CAST(:payload AS jsonb),
                :processingStatus,
                :receivedAt
            )
            ON CONFLICT (event_id) DO NOTHING
            """, nativeQuery = true)
    int insertIfAbsent(
            @Param("eventId") UUID eventId,
            @Param("correlationId") UUID correlationId,
            @Param("payload") String payload,
            @Param("processingStatus") String processingStatus,
            @Param("receivedAt") Instant receivedAt
    );
}