package com.iedev.flowmanager.application.port.out;

import com.iedev.flowmanager.domain.model.InboxEvent;

public interface InboxEventRepositoryPort {

    /**
     * Сохраняет Inbox-событие, если событие с таким eventId ещё не существует.
     *
     * @param event Inbox-событие
     * @return true, если событие сохранено; false, если оно уже существует
     */
    boolean saveIfAbsent(InboxEvent event);
}