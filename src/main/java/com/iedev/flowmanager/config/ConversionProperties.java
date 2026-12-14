package com.iedev.flowmanager.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

@ConfigurationProperties(prefix = "conversion")
public record ConversionProperties(
        Duration retentionPeriod,
        String requestTopic,
        String resultTopic,
        String dltTopic
) {
}