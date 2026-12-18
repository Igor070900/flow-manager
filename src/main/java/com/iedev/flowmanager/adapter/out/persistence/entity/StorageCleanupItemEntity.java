package com.iedev.flowmanager.adapter.out.persistence.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.util.UUID;

@Getter
@Entity
@Table(name = "storage_cleanup_items")
@NoArgsConstructor
public class StorageCleanupItemEntity {

    @Id
    private UUID id;

    @Column(nullable = false, length = 255)
    private String bucket;

    @Column(name = "object_key", nullable = false, length = 1024)
    private String objectKey;

    @Column(nullable = false, length = 20)
    private String status;

    @Column(nullable = false)
    private int attempts;

    @Column(name = "next_attempt_at", nullable = false)
    private Instant nextAttemptAt;

    @Column(name = "locked_until")
    private Instant lockedUntil;

    @Column(name = "lock_token")
    private UUID lockToken;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "deleted_at")
    private Instant deletedAt;

    @Column(name = "last_error", columnDefinition = "TEXT")
    private String lastError;

    /**
     * Резервирует запись очереди очистки за текущим обработчиком.
     *
     * @param lockToken уникальный токен текущей резервации
     * @param lockedUntil время окончания резервации
     */
    public void reserve(UUID lockToken, Instant lockedUntil) {
        this.status = "PROCESSING";
        this.lockToken = lockToken;
        this.lockedUntil = lockedUntil;
    }
}