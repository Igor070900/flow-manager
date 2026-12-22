package com.iedev.flowmanager.application.service;

import com.iedev.flowmanager.config.OutboxProperties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Duration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class OutboxRetryPolicyTest {

    private static final Duration INITIAL_DELAY = Duration.ofSeconds(10);
    private static final Duration MAX_DELAY = Duration.ofSeconds(40);

    private OutboxRetryPolicy policy;

    @BeforeEach
    void setUp() {
        policy = new OutboxRetryPolicy(createProperties(0));
    }

    @Test
    void calculateDelay_shouldReturnInitialDelayForFirstAttempt() {
        Duration result = policy.calculateDelay(1);

        assertEquals(INITIAL_DELAY, result);
    }

    @Test
    void calculateDelay_shouldIncreaseDelayExponentially() {
        Duration result = policy.calculateDelay(3);

        assertEquals(Duration.ofSeconds(40), result);
    }

    @Test
    void calculateDelay_shouldNotExceedMaximumDelay() {
        Duration result = policy.calculateDelay(5);

        assertEquals(MAX_DELAY, result);
    }

    @Test
    void calculateDelay_shouldApplyJitterWithinExpectedRange() {
        policy = new OutboxRetryPolicy(createProperties(0.5));

        Duration minExpected = Duration.ofSeconds(5);
        Duration maxExpected = Duration.ofSeconds(15);

        for (int i = 0; i < 100; i++) {
            Duration result = policy.calculateDelay(1);

            assertTrue(result.compareTo(minExpected) >= 0);
            assertTrue(result.compareTo(maxExpected) <= 0);
        }
    }

    @Test
    void calculateDelay_shouldThrowExceptionForNegativeAttempts() {
        assertThrows(
                IllegalArgumentException.class,
                () -> policy.calculateDelay(-1)
        );
    }

    private OutboxProperties createProperties(double jitterFactor) {
        return new OutboxProperties(
                50,
                Duration.ofSeconds(1),
                Duration.ofMinutes(6),
                Duration.ofSeconds(5),
                INITIAL_DELAY,
                MAX_DELAY,
                jitterFactor
        );
    }
}