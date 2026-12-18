package com.iedev.flowmanager.config;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import java.time.Duration;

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

        @NotBlank
        String requestTopic,

        @NotBlank
        String resultTopic,

        @NotBlank
        String dltTopic
) {
    @AssertTrue(message = "Duration properties must be positive")
    public boolean isDurationsPositive() {
        return isPositive(retentionPeriod)
               && isPositive(requestTimeout)
               && isPositive(timeoutPollInterval);
    }

    private static boolean isPositive(Duration duration) {
        return duration != null && !duration.isNegative() && !duration.isZero();
    }
}