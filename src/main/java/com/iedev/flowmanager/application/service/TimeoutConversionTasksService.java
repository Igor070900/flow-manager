package com.iedev.flowmanager.application.service;

import com.iedev.flowmanager.application.port.out.ConversionTaskRepositoryPort;
import com.iedev.flowmanager.config.ConversionProperties;
import com.iedev.flowmanager.domain.model.TaskError;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;

@Slf4j
@Service
@RequiredArgsConstructor
public class TimeoutConversionTasksService {

    private static final String TIMEOUT_ERROR_CODE = "CONVERSION_TIMEOUT";
    private static final String TIMEOUT_ERROR_MESSAGE = "Истекло время ожидания результата конвертации.";

    private final ConversionTaskRepositoryPort conversionTaskRepository;
    private final ConversionProperties properties;

    /**
     * Находит задачи с истёкшим сроком ожидания и переводит их в FAILED.
     *
     * <p>Выборка и обновление выполняются в одной транзакции,
     * чтобы блокировки PostgreSQL FOR UPDATE SKIP LOCKED
     * сохранялись до завершения обработки пакета.</p>
     */
    @Scheduled(fixedDelayString = "${conversion.timeout-poll-interval:1m}")
    @Transactional
    public void failExpiredTasks() {
        Instant now = Instant.now();
        Instant deadline = now.minus(properties.requestTimeout());

        var tasks = conversionTaskRepository.findExpiredProcessingTasks(
                deadline,
                properties.timeoutBatchSize()
        );

        if (tasks.isEmpty()) {
            return;
        }

        TaskError timeoutError = new TaskError(
                TIMEOUT_ERROR_CODE,
                TIMEOUT_ERROR_MESSAGE
        );

        int failedCount = 0;

        for (var task : tasks) {
            if (task.fail(timeoutError, now, properties.retentionPeriod())) {
                conversionTaskRepository.save(task);
                failedCount++;
            }
        }

        log.info("Marked {} conversion tasks as FAILED due to timeout", failedCount);
    }
}