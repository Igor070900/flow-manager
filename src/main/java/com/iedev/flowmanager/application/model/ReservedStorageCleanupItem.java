package com.iedev.flowmanager.application.model;

import java.util.UUID;

/**
 * Зарезервированная запись очереди очистки хранилища.
 *
 * @param id идентификатор записи
 * @param bucket имя bucket
 * @param objectKey ключ объекта в хранилище
 * @param lockToken токен текущего резервирования
 * @param attempts количество предыдущих неудачных попыток
 */
public record ReservedStorageCleanupItem(
        UUID id,
        String bucket,
        String objectKey,
        UUID lockToken,
        int attempts
) {
}