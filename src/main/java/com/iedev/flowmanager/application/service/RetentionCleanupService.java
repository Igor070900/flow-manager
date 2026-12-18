package com.iedev.flowmanager.application.service;

import com.iedev.flowmanager.application.port.out.ConversionTaskRepositoryPort;
import com.iedev.flowmanager.application.port.out.StorageCleanupRepositoryPort;
import com.iedev.flowmanager.config.ConversionProperties;
import com.iedev.flowmanager.domain.model.ConversionTask;
import com.iedev.flowmanager.domain.model.StorageObjectReference;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;

/**
 * Управляет удалением задач конвертации с истёкшим сроком хранения.
 *
 * <p>Перед удалением задачи добавляет связанные объекты в очередь
 * очистки хранилища. Все операции с PostgreSQL выполняются
 * в одной транзакции.</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class RetentionCleanupService {

    private final ConversionTaskRepositoryPort conversionTaskRepository;
    private final StorageCleanupRepositoryPort storageCleanupRepository;
    private final ConversionProperties properties;

    /**
     * Периодически удаляет задачи с истёкшим сроком хранения.
     */
    @Scheduled(fixedDelayString = "${conversion.retention-poll-interval:1m}")
    @Transactional
    public void processExpiredTasks() {
        Instant now = Instant.now();

        List<ConversionTask> expiredTasks =
                conversionTaskRepository.findExpiredCompletedTasks(now, properties.retentionBatchSize());

        for (ConversionTask task : expiredTasks) {
            enqueueObject(task.getSourceObject(), now);

            StorageObjectReference resultObject = task.getResultObject();
            if (resultObject != null) {
                enqueueObject(resultObject, now);
            }

            conversionTaskRepository.deleteById(task.getId());
        }

        if (!expiredTasks.isEmpty()) {
            log.info(
                    "Processed {} conversion tasks with expired retention period",
                    expiredTasks.size()
            );
        }
    }

    /**
     * Добавляет объект в очередь очистки хранилища.
     *
     * @param object ссылка на объект в хранилище
     * @param createdAt время постановки объекта в очередь
     */
    private void enqueueObject(StorageObjectReference object, Instant createdAt) {
        storageCleanupRepository.enqueue(
                object.bucket(),
                object.objectKey(),
                createdAt
        );
    }
}