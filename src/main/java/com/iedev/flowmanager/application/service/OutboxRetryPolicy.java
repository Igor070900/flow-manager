package com.iedev.flowmanager.application.service;

import com.iedev.flowmanager.config.OutboxProperties;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Calculates retry delays for failed Outbox publications.
 */

@Component
@RequiredArgsConstructor
public class OutboxRetryPolicy {

    private final OutboxProperties properties;

    /**
     * Calculates the delay before the next publication attempt.
     *
     * @param attempts the number of previously failed attempts
     * @return the delay before the next attempt
     */
    public Duration calculateDelay(int attempts) {
        if (attempts < 0) {
            throw new IllegalArgumentException("Attempts must not be negative");
        }

        int exponent = Math.min(Math.max(attempts - 1, 0), 30);
        long multiplier = 1L << exponent;

        Duration baseDelay = properties.initialRetryDelay()
                .multipliedBy(multiplier);

        if (baseDelay.compareTo(properties.maxRetryDelay()) > 0) {
            baseDelay = properties.maxRetryDelay();
        }

        long maxJitterMillis = (long) (
                baseDelay.toMillis() * properties.retryJitterFactor()
        );

        long jitterMillis = ThreadLocalRandom.current()
                .nextLong(-maxJitterMillis, maxJitterMillis + 1);

        Duration result = baseDelay.plusMillis(jitterMillis);

        return result.compareTo(properties.maxRetryDelay()) > 0
                ? properties.maxRetryDelay()
                : result;
    }
}