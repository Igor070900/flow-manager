package com.iedev.flowmanager.application.port.out;

import com.iedev.flowmanager.application.model.ReservedStorageCleanupItem;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Исходящий порт для управления очередью очистки объектов в хранилище.
 *
 * <p>Предоставляет операции постановки объектов в очередь,
 * резервирования записей для обработки и фиксации результатов
 * удаления или неудачных попыток.</p>
 */
public interface StorageCleanupRepositoryPort {

    /**
     * Добавляет объект в очередь очистки, если он ещё не зарегистрирован.
     *
     * @param bucket имя bucket
     * @param objectKey ключ объекта в хранилище
     * @param createdAt время постановки в очередь
     * @return true, если запись создана; false, если объект уже зарегистрирован
     */
    boolean enqueue(String bucket, String objectKey, Instant createdAt);

    /**
     * Резервирует доступные записи очереди очистки хранилища.
     *
     * <p>Выбирает записи со статусом PENDING, время следующей попытки которых наступило,
     * а также записи PROCESSING с истёкшим временем резервации.</p>
     *
     * <p>Для каждой записи создаётся новый lockToken, который используется
     * для защиты от изменения записи устаревшим обработчиком.</p>
     *
     * @param now текущее время
     * @param lockedUntil время окончания резервации
     * @param batchSize максимальное количество записей для резервирования
     * @return список зарезервированных записей
     */
    List<ReservedStorageCleanupItem> reservePending(
            Instant now,
            Instant lockedUntil,
            int batchSize
    );

    /**
     * Отмечает запись очереди очистки как успешно обработанную.
     *
     * <p>Изменение выполняется только при условии, что запись находится
     * в статусе PROCESSING и переданный lockToken соответствует текущему резервированию.</p>
     *
     * @param id идентификатор записи
     * @param lockToken токен текущей резервации
     * @param deletedAt время успешного удаления объекта
     * @return true, если запись успешно отмечена как удалённая
     */
    boolean markDeleted(UUID id, UUID lockToken, Instant deletedAt);

    /**
     * Регистрирует неудачную попытку удаления объекта.
     *
     * <p>Увеличивает счётчик попыток, устанавливает время следующей попытки,
     * сохраняет описание ошибки и освобождает текущее резервирование.</p>
     *
     * <p>Изменение выполняется только при условии, что запись находится
     * в статусе PROCESSING и переданный lockToken соответствует текущему резервированию.
     * Это защищает состояние БД от конкурирующих обработчиков.</p>
     *
     * @param id идентификатор записи
     * @param lockToken токен текущей резервации
     * @param nextAttemptAt время следующей попытки удаления
     * @param error описание последней ошибки
     * @return true, если информация о неудачной попытке успешно сохранена
     */
    boolean markFailed(
            UUID id,
            UUID lockToken,
            Instant nextAttemptAt,
            String error
    );
}