package com.iedev.flowmanager.adapter.out.persistence.repository;

import com.iedev.flowmanager.adapter.out.persistence.entity.StorageCleanupItemEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public interface StorageCleanupItemJpaRepository
        extends JpaRepository<StorageCleanupItemEntity, UUID> {

    @Modifying
    @Query(value = """
            INSERT INTO storage_cleanup_items (
                id,
                bucket,
                object_key,
                status,
                attempts,
                next_attempt_at,
                created_at
            ) VALUES (
                :id,
                :bucket,
                :objectKey,
                'PENDING',
                0,
                :createdAt,
                :createdAt
            )
            ON CONFLICT (bucket, object_key) DO NOTHING
            """, nativeQuery = true)
    int insertIfAbsent(
            @Param("id") UUID id,
            @Param("bucket") String bucket,
            @Param("objectKey") String objectKey,
            @Param("createdAt") Instant createdAt
    );

    @Query(value = """
        SELECT *
        FROM storage_cleanup_items
        WHERE (status = 'PENDING' AND next_attempt_at <= :now)
           OR (status = 'PROCESSING' AND locked_until <= :now)
        ORDER BY created_at
        LIMIT :batchSize
        FOR UPDATE SKIP LOCKED
        """, nativeQuery = true)
    List<StorageCleanupItemEntity> findAvailableForUpdate(
            @Param("now") Instant now,
            @Param("batchSize") int batchSize
    );

    @Modifying
    @Query(value = """
        UPDATE storage_cleanup_items
        SET status = 'DELETED',
            deleted_at = :deletedAt,
            locked_until = null,
            lock_token = null,
            last_error = null
        WHERE id = :id
          AND status = 'PROCESSING'
          AND lock_token = :lockToken
        """, nativeQuery = true)
    int markDeleted(
            @Param("id") UUID id,
            @Param("lockToken") UUID lockToken,
            @Param("deletedAt") Instant deletedAt
    );

    @Modifying
    @Query(value = """
        UPDATE storage_cleanup_items
        SET status = 'PENDING',
            attempts = attempts + 1,
            next_attempt_at = :nextAttemptAt,
            locked_until = null,
            lock_token = null,
            last_error = :error
        WHERE id = :id
          AND status = 'PROCESSING'
          AND lock_token = :lockToken
        """, nativeQuery = true)
    int markFailed(
            @Param("id") UUID id,
            @Param("lockToken") UUID lockToken,
            @Param("nextAttemptAt") Instant nextAttemptAt,
            @Param("error") String error
    );
}