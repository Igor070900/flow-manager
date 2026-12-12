package com.iedev.flowmanager.adapter.out.persistence.repository;

import com.iedev.flowmanager.adapter.out.persistence.entity.OutboxEventEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public interface OutboxEventJpaRepository extends JpaRepository<OutboxEventEntity, UUID> {

    @Query(value = """
        SELECT *
        FROM outbox_events
        WHERE (status = 'PENDING' AND next_attempt_at <= :now)
           OR (status = 'PROCESSING' AND locked_until <= :now)
        ORDER BY created_at
        LIMIT :batchSize
        FOR UPDATE SKIP LOCKED
        """, nativeQuery = true)
    List<OutboxEventEntity> findAvailableForUpdate(
            @Param("now") Instant now,
            @Param("batchSize") int batchSize
    );

    @Modifying
    @Query("""
        UPDATE OutboxEventEntity e
        SET e.status = 'PUBLISHED',
            e.publishedAt = :publishedAt,
            e.lockedUntil = null,
            e.lockToken = null,
            e.lastError = null
        WHERE e.id = :eventId
          AND e.status = 'PROCESSING'
          AND e.lockToken = :lockToken
        """)
    int markPublished(
            @Param("eventId") UUID eventId,
            @Param("lockToken") UUID lockToken,
            @Param("publishedAt") Instant publishedAt
    );

    @Modifying
    @Query("""
        UPDATE OutboxEventEntity e
        SET e.status = 'PENDING',
            e.attempts = e.attempts + 1,
            e.nextAttemptAt = :nextAttemptAt,
            e.lockedUntil = null,
            e.lockToken = null,
            e.lastError = :error
        WHERE e.id = :eventId
          AND e.status = 'PROCESSING'
          AND e.lockToken = :lockToken
        """)
    int markFailed(
            @Param("eventId") UUID eventId,
            @Param("lockToken") UUID lockToken,
            @Param("nextAttemptAt") Instant nextAttemptAt,
            @Param("error") String error
    );

}