package com.iedev.flowmanager.domain.model;

/**
 * Статусы обработки события в Inbox.
 */
public enum InboxProcessingStatus {

    /**
     * Событие успешно обработано.
     */
    PROCESSED,

    /**
     * Получен результат для задачи, которая уже завершилась по таймауту.
     */
    LATE_RESULT,

    /**
     * Получен результат для неизвестной задачи.
     */
    UNKNOWN_TASK
}