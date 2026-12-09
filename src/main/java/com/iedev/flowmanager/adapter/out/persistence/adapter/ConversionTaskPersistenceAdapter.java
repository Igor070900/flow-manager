package com.iedev.flowmanager.adapter.out.persistence.adapter;

import com.iedev.flowmanager.adapter.out.persistence.entity.ConversionTaskEntity;
import com.iedev.flowmanager.adapter.out.persistence.repository.ConversionTaskJpaRepository;
import com.iedev.flowmanager.application.port.out.ConversionTaskRepositoryPort;
import com.iedev.flowmanager.domain.model.ConversionTask;
import com.iedev.flowmanager.domain.model.StorageObjectReference;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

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
}