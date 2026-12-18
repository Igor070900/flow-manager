package com.iedev.flowmanager.adapter.out.persistence.adapter;

import com.iedev.flowmanager.adapter.out.persistence.repository.StorageCleanupItemJpaRepository;
import com.iedev.flowmanager.application.port.out.StorageCleanupRepositoryPort;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.UUID;

@Component
@RequiredArgsConstructor
public class StorageCleanupPersistenceAdapter implements StorageCleanupRepositoryPort {

    private final StorageCleanupItemJpaRepository repository;

    @Override
    public boolean enqueue(String bucket, String objectKey, Instant createdAt) {
        int insertedRows = repository.insertIfAbsent(
                UUID.randomUUID(),
                bucket,
                objectKey,
                createdAt
        );

        return insertedRows == 1;
    }
}