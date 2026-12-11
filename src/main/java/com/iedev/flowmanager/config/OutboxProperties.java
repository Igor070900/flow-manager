package com.iedev.flowmanager.config;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Positive;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import java.time.Duration;

@Validated
@ConfigurationProperties(prefix = "outbox")
public record OutboxProperties(
        @Positive
        int batchSize,

        Duration pollInterval,

        Duration reservationDuration,

        Duration sendTimeout,

        Duration initialRetryDelay,

        Duration maxRetryDelay,

        @DecimalMin("0.0")
        @DecimalMax("1.0")
        double retryJitterFactor
) {
    @AssertTrue(message = "Invalid outbox duration configuration")
    public boolean isDurationsValid() {
        return pollInterval != null && !pollInterval.isNegative() && !pollInterval.isZero()
               && reservationDuration != null && !reservationDuration.isNegative() && !reservationDuration.isZero()
               && sendTimeout != null && !sendTimeout.isNegative() && !sendTimeout.isZero()
               && initialRetryDelay != null && !initialRetryDelay.isNegative() && !initialRetryDelay.isZero()
               && maxRetryDelay != null && !maxRetryDelay.isNegative() && !maxRetryDelay.isZero()
               && maxRetryDelay.compareTo(initialRetryDelay) >= 0;
    }
}