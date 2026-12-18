package com.iedev.flowmanager.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

@ConfigurationProperties(prefix = "conversion")
public record ConversionProperties(
        Duration retentionPeriod,
        Duration requestTimeout,
        Duration timeoutPollInterval,
        int timeoutBatchSize,
        String requestTopic,
        String resultTopic,
        String dltTopic
) {
}