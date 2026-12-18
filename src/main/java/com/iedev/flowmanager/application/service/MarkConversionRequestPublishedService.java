package com.iedev.flowmanager.application.service;

import com.iedev.flowmanager.application.port.out.ConversionTaskRepositoryPort;
import com.iedev.flowmanager.application.port.out.OutboxEventRepositoryPort;
import com.iedev.flowmanager.domain.model.ConversionTask;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.UUID;

/**
 * Фиксирует успешную публикацию запроса на конвертацию.
 *
 * <p>В одной транзакции отмечает Outbox-событие как опубликованное
 * и сохраняет время публикации в связанной задаче конвертации.</p>
 */
@Service
@RequiredArgsConstructor
public class MarkConversionRequestPublishedService {

    private final OutboxEventRepositoryPort outboxEventRepository;
    private final ConversionTaskRepositoryPort conversionTaskRepository;

    /**
     * Фиксирует успешную публикацию запроса на конвертацию.
     *
     * @param eventId идентификатор Outbox-события
     * @param aggregateId идентификатор задачи конвертации
     * @param lockToken токен текущей резервации
     * @param publishedAt время успешной публикации
     * @return true, если Outbox-событие и задача обновлены
     */
    @Transactional
    public boolean markPublished(
            UUID eventId,
            UUID aggregateId,
            UUID lockToken,
            Instant publishedAt
    ) {
        boolean published = outboxEventRepository.markPublished(
                eventId,
                lockToken,
                publishedAt
        );

        if (!published) {
            return false;
        }

        ConversionTask task = conversionTaskRepository.findByIdForUpdate(aggregateId)
                .orElseThrow(() -> new IllegalStateException(
                        "Conversion task not found: " + aggregateId
                ));

        task.markRequestPublished(publishedAt);
        conversionTaskRepository.save(task);

        return true;
    }
}