package com.iedev.flowmanager.adapter.out.persistence.repository;

import com.iedev.flowmanager.adapter.out.persistence.entity.StorageCleanupItemEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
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
}