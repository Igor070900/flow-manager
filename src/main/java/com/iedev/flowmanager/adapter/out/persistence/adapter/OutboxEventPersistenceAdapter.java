package com.iedev.flowmanager.adapter.out.persistence.adapter;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.iedev.flowmanager.adapter.out.persistence.entity.OutboxEventEntity;
import com.iedev.flowmanager.adapter.out.persistence.repository.OutboxEventJpaRepository;
import com.iedev.flowmanager.application.model.ReservedOutboxEvent;
import com.iedev.flowmanager.application.port.out.OutboxEventRepositoryPort;
import com.iedev.flowmanager.domain.model.OutboxEvent;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Component
@RequiredArgsConstructor
public class OutboxEventPersistenceAdapter implements OutboxEventRepositoryPort {

    private final OutboxEventJpaRepository repository;
    private final ObjectMapper objectMapper;

    @Override
    public void save(OutboxEvent event) {
        var entity = new OutboxEventEntity();

        entity.setId(event.id());
        entity.setAggregateId(event.aggregateId());
        entity.setEventType(event.eventType());
        entity.setTopic(event.topic());

        try {
            entity.setPayload(objectMapper.readTree(event.payload()));
        } catch (JsonProcessingException exception) {
            throw new IllegalArgumentException("Invalid Outbox event payload", exception);
        }

        entity.setStatus("PENDING");
        entity.setAttempts(0);
        entity.setNextAttemptAt(event.nextAttemptAt());
        entity.setCreatedAt(event.createdAt());

        repository.save(entity);
    }

    @Override
    @Transactional
    public List<ReservedOutboxEvent> reservePending(Instant now, Instant lockedUntil, int batchSize) {
        var events = repository.findAvailableForUpdate(now, batchSize);

        return events.stream()
                .map(entity -> {
                    UUID lockToken = UUID.randomUUID();

                    entity.setStatus("PROCESSING");
                    entity.setLockedUntil(lockedUntil);
                    entity.setLockToken(lockToken);

                    return new ReservedOutboxEvent(
                            entity.getId(),
                            entity.getTopic(),
                            entity.getPayload().toString(),
                            lockToken,
                            entity.getAttempts()
                    );
                })
                .toList();
    }

    @Override
    @Transactional
    public boolean markPublished(UUID eventId, UUID lockToken, Instant publishedAt) {
        return repository.markPublished(eventId, lockToken, publishedAt) == 1;
    }

    @Override
    @Transactional
    public boolean markFailed(UUID eventId, UUID lockToken, Instant nextAttemptAt, String error) {
        return repository.markFailed(eventId, lockToken, nextAttemptAt, error) == 1;
    }
}