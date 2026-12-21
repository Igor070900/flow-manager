package com.iedev.flowmanager.adapter.out.persistence.adapter;

import com.iedev.flowmanager.adapter.out.persistence.entity.StorageCleanupItemEntity;
import com.iedev.flowmanager.adapter.out.persistence.repository.StorageCleanupItemJpaRepository;
import com.iedev.flowmanager.application.model.ReservedStorageCleanupItem;
import com.iedev.flowmanager.application.port.out.StorageCleanupRepositoryPort;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Реализует операции с очередью очистки объектов в БД.
 */
@Component
@RequiredArgsConstructor
public class StorageCleanupPersistenceAdapter implements StorageCleanupRepositoryPort {

    private final StorageCleanupItemJpaRepository repository;

    /**
     * Добавляет объект в очередь очистки, если он ещё не зарегистрирован.
     *
     * @param bucket имя bucket
     * @param objectKey ключ объекта в хранилище
     * @param createdAt время создания записи
     * @return true, если запись была добавлена
     */
    @Override
    @Transactional
    public boolean enqueue(String bucket, String objectKey, Instant createdAt) {
        int insertedRows = repository.insertIfAbsent(
                UUID.randomUUID(),
                bucket,
                objectKey,
                createdAt
        );

        return insertedRows == 1;
    }

    /**
     * Резервирует доступные записи очереди для обработки.
     *
     * <p>Выборка выполняется с блокировкой строк. Для каждой записи
     * создаётся новый lockToken, который защищает последующие изменения
     * от устаревших обработчиков.</p>
     *
     * @param now текущее время
     * @param lockedUntil время окончания резервации
     * @param batchSize максимальное количество записей
     * @return список зарезервированных записей
     */
    @Override
    @Transactional
    public List<ReservedStorageCleanupItem> reservePending(
            Instant now,
            Instant lockedUntil,
            int batchSize
    ) {
        List<StorageCleanupItemEntity> entities = repository.findAvailableForUpdate(now, batchSize);

        return entities.stream()
                .map(entity -> {
                    UUID lockToken = UUID.randomUUID();
                    entity.reserve(lockToken, lockedUntil);

                    return new ReservedStorageCleanupItem(
                            entity.getId(),
                            entity.getBucket(),
                            entity.getObjectKey(),
                            lockToken,
                            entity.getAttempts()
                    );
                })
                .toList();
    }

    /**
     * Фиксирует успешное удаление объекта из хранилища.
     *
     * <p>Изменение выполняется только при совпадении lockToken,
     * принадлежащего текущей резервации.</p>
     *
     * @param id идентификатор записи очереди
     * @param lockToken токен текущей резервации
     * @param deletedAt время успешного удаления
     * @return true, если запись была обновлена
     */
    @Override
    @Transactional
    public boolean markDeleted(UUID id, UUID lockToken, Instant deletedAt) {
        return repository.markDeleted(id, lockToken, deletedAt) == 1;
    }

    /**
     * Фиксирует неудачную попытку удаления объекта.
     *
     * <p>Увеличивает счётчик попыток, сохраняет ошибку и возвращает запись
     * в PENDING для последующей обработки.</p>
     *
     * @param id идентификатор записи очереди
     * @param lockToken токен текущей резервации
     * @param nextAttemptAt время следующей попытки
     * @param error описание ошибки
     * @return true, если запись была обновлена
     */
    @Override
    @Transactional
    public boolean markFailed(
            UUID id,
            UUID lockToken,
            Instant nextAttemptAt,
            String error
    ) {
        return repository.markFailed(id, lockToken, nextAttemptAt, error) == 1;
    }
}