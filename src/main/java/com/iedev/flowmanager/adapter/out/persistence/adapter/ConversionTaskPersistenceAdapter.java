package com.iedev.flowmanager.adapter.out.persistence.adapter;

import com.iedev.flowmanager.adapter.out.persistence.entity.ConversionTaskEntity;
import com.iedev.flowmanager.adapter.out.persistence.repository.ConversionTaskJpaRepository;
import com.iedev.flowmanager.application.port.out.ConversionTaskRepositoryPort;
import com.iedev.flowmanager.domain.model.ConversionTask;
import com.iedev.flowmanager.domain.model.StorageObjectReference;
import com.iedev.flowmanager.domain.model.TaskError;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Адаптер для работы с задачами конвертации в базе данных.
 *
 * <p>Преобразует доменные модели задач конвертации в JPA-сущности
 * и сохраняет их с помощью Spring Data JPA.</p>
 */
@Component
@RequiredArgsConstructor
public class ConversionTaskPersistenceAdapter implements ConversionTaskRepositoryPort {

    private final ConversionTaskJpaRepository repository;

    @Override
    public void save(ConversionTask task) {
        var entity = new ConversionTaskEntity();

        entity.setId(task.getId());
        entity.setStatus(task.getStatus());

        entity.setSourceBucket(task.getSourceObject().bucket());
        entity.setSourceObjectKey(task.getSourceObject().objectKey());
        entity.setSourceFileName(task.getSourceObject().fileName());

        entity.setRequestEventId(task.getRequestEventId());
        entity.setRequestPublishedAt(task.getRequestPublishedAt());

        StorageObjectReference resultObject = task.getResultObject();
        if (resultObject != null) {
            entity.setResultBucket(resultObject.bucket());
            entity.setResultObjectKey(resultObject.objectKey());
            entity.setResultFileName(resultObject.fileName());
        }

        entity.setCreatedAt(task.getCreatedAt());
        entity.setCompletedAt(task.getCompletedAt());
        entity.setExpiresAt(task.getExpiresAt());

        if (task.getError() != null) {
            entity.setErrorCode(task.getError().code());
            entity.setErrorMessage(task.getError().message());
        }

        repository.save(entity);
    }

    @Override
    public Optional<ConversionTask> findByRequestEventId(UUID requestEventId) {
        return repository.findByRequestEventId(requestEventId)
                .map(this::toDomain);
    }

    private ConversionTask toDomain(ConversionTaskEntity entity) {
        StorageObjectReference sourceObject = new StorageObjectReference(
                entity.getSourceBucket(),
                entity.getSourceObjectKey(),
                entity.getSourceFileName()
        );

        StorageObjectReference resultObject = null;
        if (entity.getResultBucket() != null) {
            resultObject = new StorageObjectReference(
                    entity.getResultBucket(),
                    entity.getResultObjectKey(),
                    entity.getResultFileName()
            );
        }

        TaskError error = null;
        if (entity.getErrorCode() != null) {
            error = new TaskError(
                    entity.getErrorCode(),
                    entity.getErrorMessage()
            );
        }

        return ConversionTask.restore(
                entity.getId(),
                sourceObject,
                entity.getRequestEventId(),
                entity.getCreatedAt(),
                entity.getStatus(),
                entity.getRequestPublishedAt(),
                resultObject,
                entity.getCompletedAt(),
                error,
                entity.getExpiresAt()
        );
    }

    @Override
    public Optional<ConversionTask> findById(UUID id) {
        return repository.findById(id)
                .map(this::toDomain);
    }

    @Override
    public Optional<ConversionTask> findByIdForUpdate(UUID id) {
        return repository.findByIdForUpdate(id)
                .map(this::toDomain);
    }

    @Override
    public List<ConversionTask> findExpiredProcessingTasks(Instant deadline, int limit) {
        return repository.findExpiredProcessingTasks(deadline, limit)
                .stream()
                .map(this::toDomain)
                .toList();
    }

    @Override
    public List<ConversionTask> findExpiredCompletedTasks(Instant now, int limit) {
        return repository.findExpiredCompletedTasks(now, limit)
                .stream()
                .map(this::toDomain)
                .toList();
    }

    @Override
    @Transactional
    public void deleteById(UUID id) {
        repository.deleteById(id);
    }
}