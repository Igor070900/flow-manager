
package com.iedev.flowmanager.adapter.out.persistence.adapter;

import com.iedev.flowmanager.adapter.out.persistence.repository.InboxEventJpaRepository;
import com.iedev.flowmanager.application.port.out.InboxEventRepositoryPort;
import com.iedev.flowmanager.domain.model.InboxEvent;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class InboxEventPersistenceAdapter implements InboxEventRepositoryPort {

    private final InboxEventJpaRepository inboxEventJpaRepository;

    /**
     * Сохраняет Inbox-событие, если оно ещё не было зарегистрировано.
     *
     * @param event Inbox-событие
     * @return true, если событие сохранено; false, если оно уже существует
     */
    @Override
    public boolean saveIfAbsent(InboxEvent event) {
        int insertedRows = inboxEventJpaRepository.insertIfAbsent(
                event.eventId(),
                event.correlationId(),
                event.payload(),
                event.processingStatus().name(),
                event.receivedAt()
        );

        return insertedRows == 1;
    }
}
