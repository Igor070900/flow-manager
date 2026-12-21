package com.iedev.flowmanager.config;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import java.time.Duration;

/**
 * Настройки обработки задач конвертации.
 *
 * @param retentionPeriod срок хранения завершённых задач и связанных объектов
 * @param requestTimeout максимальное время ожидания результата конвертации
 * @param timeoutPollInterval интервал проверки задач с истёкшим timeout
 * @param timeoutBatchSize максимальное количество задач для проверки timeout
 * @param retentionPollInterval интервал проверки задач с истёкшим сроком хранения
 * @param retentionBatchSize максимальное количество задач для retention cleanup
 * @param requestTopic Kafka topic для запросов на конвертацию
 * @param resultTopic Kafka topic с результатами конвертации
 * @param dltTopic Kafka topic для сообщений, не обработанных consumer
 */
@Validated
@ConfigurationProperties(prefix = "conversion")
public record ConversionProperties(
        @NotNull
        Duration retentionPeriod,

        @NotNull
        Duration requestTimeout,

        @NotNull
        Duration timeoutPollInterval,

        @Positive
        int timeoutBatchSize,

        @NotNull
        Duration retentionPollInterval,

        @Positive
        int retentionBatchSize,

        @NotBlank
        String requestTopic,

        @NotBlank
        String resultTopic,

        @NotBlank
        String dltTopic
) {

    /**
     * Проверяет, что все временные настройки имеют положительные значения.
     *
     * @return true, если все Duration больше нуля
     */
    @AssertTrue(message = "Duration properties must be positive")
    public boolean isDurationsPositive() {
        return isPositive(retentionPeriod)
               && isPositive(requestTimeout)
               && isPositive(timeoutPollInterval)
               && isPositive(retentionPollInterval);
    }

    private static boolean isPositive(Duration duration) {
        return duration != null && !duration.isNegative() && !duration.isZero();
    }
}