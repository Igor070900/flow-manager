package com.iedev.flowmanager.application.port.out;

import java.time.Instant;

public interface StorageCleanupRepositoryPort {

    /**
     * Добавляет объект в очередь очистки, если он ещё не зарегистрирован.
     *
     * @param bucket имя бакета
     * @param objectKey ключ объекта в хранилище
     * @param createdAt время постановки в очередь
     * @return true, если запись создана; false, если объект уже зарегистрирован
     */
    boolean enqueue(String bucket, String objectKey, Instant createdAt);
}