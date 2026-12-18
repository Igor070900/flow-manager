package com.iedev.flowmanager.application.service;

import com.iedev.flowmanager.application.model.ReservedStorageCleanupItem;
import com.iedev.flowmanager.application.port.out.ObjectStoragePort;
import com.iedev.flowmanager.application.port.out.StorageCleanupRepositoryPort;
import com.iedev.flowmanager.config.CleanupProperties;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.List;

/**
 * Выполняет фоновую очистку объектов из хранилища.
 *
 * <p>Резервирует записи очереди, удаляет соответствующие объекты
 * и фиксирует результат обработки. Ошибки отдельных записей
 * не прерывают обработку остальных элементов batch.</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class StorageCleanupService {

    private final StorageCleanupRepositoryPort cleanupRepository;
    private final ObjectStoragePort objectStorage;
    private final CleanupRetryPolicy retryPolicy;
    private final CleanupProperties properties;

    /**
     * Периодически обрабатывает доступные записи очереди очистки.
     */
    @Scheduled(fixedDelayString = "${cleanup.poll-interval:1s}")
    public void processPendingItems() {
        Instant now = Instant.now();

        List<ReservedStorageCleanupItem> items =
                cleanupRepository.reservePending(
                        now,
                        now.plus(properties.reservationDuration()),
                        properties.batchSize()
                );

        for (ReservedStorageCleanupItem item : items) {
            try {
                process(item);
            } catch (Exception exception) {
                log.error("Unexpected error while processing storage cleanup item {}", item.id(), exception);
            }
        }
    }

    /**
     * Удаляет объект из хранилища и фиксирует результат.
     *
     * @param item зарезервированная запись очереди очистки
     */
    private void process(ReservedStorageCleanupItem item) {
        try {
            objectStorage.delete(item.bucket(), item.objectKey());
        } catch (Exception exception) {
            handleFailure(item, exception);
            return;
        }

        boolean markedDeleted = cleanupRepository.markDeleted(
                item.id(),
                item.lockToken(),
                Instant.now()
        );

        if (!markedDeleted) {
            log.warn(
                    "Could not mark storage cleanup item {} as deleted because its reservation is no longer valid",
                    item.id()
            );
        }
    }

    /**
     * Регистрирует ошибку удаления и планирует следующую попытку.
     *
     * @param item зарезервированная запись очереди очистки
     * @param exception исключение, возникшее при удалении объекта
     */
    private void handleFailure(
            ReservedStorageCleanupItem item,
            Exception exception
    ) {
        Instant nextAttemptAt = Instant.now().plus(retryPolicy.calculateDelay(item.attempts() + 1));

        String error = getErrorMessage(exception);

        boolean markedFailed = cleanupRepository.markFailed(
                item.id(),
                item.lockToken(),
                nextAttemptAt,
                error
        );

        if (markedFailed) {
            log.warn(
                    "Failed to delete storage object for cleanup item {}. Next attempt at {}",
                    item.id(),
                    nextAttemptAt,
                    exception
            );
        } else {
            log.warn(
                    "Could not update failed storage cleanup item {} because its reservation is no longer valid",
                    item.id()
            );
        }
    }

    private String getErrorMessage(Exception exception) {
        String message = exception.getMessage();

        return message != null ? message : exception.getClass().getSimpleName();
    }
}