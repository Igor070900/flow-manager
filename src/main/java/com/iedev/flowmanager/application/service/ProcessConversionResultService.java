package com.iedev.flowmanager.application.service;

import com.iedev.flowmanager.application.event.ConversionResultEvent;
import com.iedev.flowmanager.application.port.in.ProcessConversionResultUseCase;
import com.iedev.flowmanager.application.port.out.ConversionTaskRepositoryPort;
import com.iedev.flowmanager.application.port.out.InboxEventRepositoryPort;
import com.iedev.flowmanager.application.port.out.StorageCleanupRepositoryPort;
import com.iedev.flowmanager.config.ConversionProperties;
import com.iedev.flowmanager.domain.model.ConversionStatus;
import com.iedev.flowmanager.domain.model.ConversionTask;
import com.iedev.flowmanager.domain.model.InboxEvent;
import com.iedev.flowmanager.domain.model.InboxProcessingStatus;
import com.iedev.flowmanager.domain.model.StorageObjectReference;
import com.iedev.flowmanager.domain.model.TaskError;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Objects;

@Service
@RequiredArgsConstructor
public class ProcessConversionResultService implements ProcessConversionResultUseCase {

    private final ConversionTaskRepositoryPort conversionTaskRepository;
    private final InboxEventRepositoryPort inboxEventRepository;
    private final ConversionProperties conversionProperties;
    private final StorageCleanupRepositoryPort storageCleanupRepository;
    private static final String TIMEOUT_ERROR_CODE = "CONVERSION_TIMEOUT";
    private static final String TIMEOUT_ERROR_MESSAGE = "Истекло время ожидания результата конвертации.";

    /**
     * Обрабатывает результат конвертации и регистрирует его в Inbox.
     *
     * @param event событие с результатом конвертации
     * @param payload исходное содержимое Kafka-сообщения
     */
    @Override
    @Transactional
    public void process(ConversionResultEvent event, String payload) {
        Objects.requireNonNull(event, "event must not be null");
        Objects.requireNonNull(payload, "payload must not be null");

        var taskOptional = conversionTaskRepository.findByRequestEventId(event.correlationId());

        if (taskOptional.isEmpty()) {
            saveInboxEvent(event, payload, InboxProcessingStatus.UNKNOWN_TASK);
            return;
        }

        var task = taskOptional.get();

        if (!task.getId().equals(event.fileId())) {
            throw new IllegalArgumentException("fileId does not match the task identified by correlationId");
        }

        if (task.getStatus() != ConversionStatus.PROCESSING) {
            boolean saved = saveInboxEvent(event, payload, InboxProcessingStatus.LATE_RESULT);

            if (saved && "COMPLETED".equals(event.status()) && event.result() != null) {
                storageCleanupRepository.enqueue(
                        event.result().bucket(),
                        event.result().objectKey(),
                        Instant.now()
                );
            }

            return;
        }

        Objects.requireNonNull(event.completedAt(), "completedAt must not be null");

        Instant requestPublishedAt = Objects.requireNonNull(
                task.getRequestPublishedAt(),
                "requestPublishedAt must not be null"
        );

        Instant deadline = requestPublishedAt.plus(conversionProperties.requestTimeout());

        if (event.completedAt().isAfter(deadline)) {
            boolean saved = saveInboxEvent(event, payload, InboxProcessingStatus.LATE_RESULT);

            if (!saved) {
                return;
            }

            task.fail(
                    new TaskError(TIMEOUT_ERROR_CODE, TIMEOUT_ERROR_MESSAGE),
                    Instant.now(),
                    conversionProperties.retentionPeriod()
            );

            conversionTaskRepository.save(task);

            if ("COMPLETED".equals(event.status()) && event.result() != null) {
                storageCleanupRepository.enqueue(
                        event.result().bucket(),
                        event.result().objectKey(),
                        Instant.now()
                );
            }

            return;
        }

        boolean saved = saveInboxEvent(event, payload, InboxProcessingStatus.PROCESSED);

        if (!saved) {
            return;
        }

        applyResult(task, event);
        conversionTaskRepository.save(task);
    }

    private boolean saveInboxEvent(
            ConversionResultEvent event,
            String payload,
            InboxProcessingStatus processingStatus
    ) {
        var inboxEvent = new InboxEvent(
                event.eventId(),
                event.correlationId(),
                payload,
                processingStatus,
                Instant.now()
        );

        return inboxEventRepository.saveIfAbsent(inboxEvent);
    }

    private void applyResult(ConversionTask task, ConversionResultEvent event) {
        Objects.requireNonNull(event.completedAt(), "completedAt must not be null");

        switch (event.status()) {
            case "COMPLETED" -> {
                var result = Objects.requireNonNull(
                        event.result(),
                        "result must not be null for COMPLETED status"
                );

                var resultObject = new StorageObjectReference(
                        result.bucket(),
                        result.objectKey(),
                        result.fileName()
                );

                if (event.error() != null) {
                    throw new IllegalArgumentException("error must be null for COMPLETED status");
                }

                boolean completed = task.complete(
                        resultObject,
                        event.completedAt(),
                        conversionProperties.retentionPeriod()
                );
                if (!completed) {
                    throw new IllegalStateException("Failed to complete conversion task: " + task.getId());
                }
            }
            case "FAILED" -> {
                var error = Objects.requireNonNull(
                        event.error(),
                        "error must not be null for FAILED status"
                );

                if (event.result() != null) {
                    throw new IllegalArgumentException("result must be null for FAILED status");
                }

                boolean failed = task.fail(
                        new TaskError(error.code(), error.message()),
                        event.completedAt(),
                        conversionProperties.retentionPeriod()
                );
                if (!failed) {
                    throw new IllegalStateException("Failed to fail conversion task: " + task.getId());
                }
            }
            default -> throw new IllegalArgumentException("Unsupported conversion result status: " + event.status());
        }
    }
}