package com.iedev.flowmanager.domain.model;

import java.util.Objects;

/**
 * Представляет ссылку на объект, хранящийся во внешнем хранилище.
 *
 * @param bucket имя бакета хранилища
 * @param objectKey уникальный ключ объекта внутри бакета
 * @param fileName исходное имя файла
 */
public record StorageObjectReference (
        String bucket,
        String objectKey,
        String fileName
) {
    public StorageObjectReference {
        Objects.requireNonNull(bucket, "bucket must not be null");
        Objects.requireNonNull(objectKey, "objectKey must not be null");
        Objects.requireNonNull(fileName, "fileName must not be null");

        if (bucket.isBlank()) {
            throw new IllegalArgumentException("bucket must not be blank");
        }
        if (objectKey.isBlank()) {
            throw new IllegalArgumentException("objectKey must not be blank");
        }
        if (fileName.isBlank()) {
            throw new IllegalArgumentException("fileName must not be blank");
        }
    }
}