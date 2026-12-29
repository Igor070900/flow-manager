package com.iedev.flowmanager.adapter.out.persistence.adapter;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.iedev.flowmanager.application.model.ReservedOutboxEvent;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

@Testcontainers
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({
        OutboxEventPersistenceAdapter.class,
        OutboxEventPersistenceAdapterTest.TestConfig.class
})
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class OutboxEventPersistenceAdapterTest {

    @Container
    static final PostgreSQLContainer<?> POSTGRES =
            new PostgreSQLContainer<>("postgres:16-alpine");

    @DynamicPropertySource
    static void configureProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
    }

    @Autowired
    private OutboxEventPersistenceAdapter adapter;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @BeforeEach
    void cleanDatabase() {
        jdbcTemplate.execute("DELETE FROM outbox_events");
    }

    // тест на успешное резервирование доступного Outbox-события
    @Test
    void reservePending_shouldReserveAvailableEvent() {
        UUID eventId = UUID.randomUUID();
        UUID aggregateId = UUID.randomUUID();

        Instant now = Instant.parse("2026-01-01T10:00:00Z");
        Instant lockedUntil = now.plusSeconds(60);

        insertPendingEvent(eventId, aggregateId, now.minusSeconds(10), now);

        List<ReservedOutboxEvent> reservedEvents =
                adapter.reservePending(now, lockedUntil, 10);

        assertThat(reservedEvents).hasSize(1);

        ReservedOutboxEvent reserved = reservedEvents.getFirst();

        assertThat(reserved.id()).isEqualTo(eventId);
        assertThat(reserved.aggregateId()).isEqualTo(aggregateId);
        assertThat(reserved.lockToken()).isNotNull();
        assertThat(reserved.attempts()).isZero();

        String status = jdbcTemplate.queryForObject(
                "SELECT status FROM outbox_events WHERE id = ?",
                String.class,
                eventId
        );

        Timestamp actualLockedUntil = jdbcTemplate.queryForObject(
                "SELECT locked_until FROM outbox_events WHERE id = ?",
                Timestamp.class,
                eventId
        );

        UUID actualLockToken = jdbcTemplate.queryForObject(
                "SELECT lock_token FROM outbox_events WHERE id = ?",
                UUID.class,
                eventId
        );

        assertThat(status).isEqualTo("PROCESSING");
        assertThat(actualLockedUntil.toInstant()).isEqualTo(lockedUntil);
        assertThat(actualLockToken).isEqualTo(reserved.lockToken());
    }

    private void insertPendingEvent(
            UUID eventId,
            UUID aggregateId,
            Instant nextAttemptAt,
            Instant createdAt
    ) {
        jdbcTemplate.update("""
                INSERT INTO outbox_events (
                    id,
                    aggregate_id,
                    event_type,
                    topic,
                    payload,
                    status,
                    attempts,
                    next_attempt_at,
                    created_at
                )
                VALUES (?, ?, ?, ?, CAST(? AS jsonb), ?, ?, ?, ?)
                """,
                eventId,
                aggregateId,
                "CONVERSION_REQUESTED",
                "to-convert",
                "{\"eventId\":\"" + eventId + "\"}",
                "PENDING",
                0,
                Timestamp.from(nextAttemptAt),
                Timestamp.from(createdAt)
        );
    }

    @TestConfiguration
    static class TestConfig {

        @Bean
        @Primary
        ObjectMapper objectMapper() {
            return new ObjectMapper();
        }
    }

    // тест успешной публикации
    @Test
    void markPublished_shouldPublishEventWhenLockTokenMatches() {
        UUID eventId = UUID.randomUUID();
        UUID aggregateId = UUID.randomUUID();
        Instant now = Instant.parse("2026-01-01T10:00:00Z");
        Instant lockedUntil = now.plusSeconds(60);
        Instant publishedAt = now.plusSeconds(10);

        insertPendingEvent(eventId, aggregateId, now, now);

        List<ReservedOutboxEvent> reservedEvents =
                adapter.reservePending(now, lockedUntil, 10);

        ReservedOutboxEvent reserved = reservedEvents.getFirst();

        boolean result = adapter.markPublished(
                eventId,
                reserved.lockToken(),
                publishedAt
        );

        assertThat(result).isTrue();

        String status = jdbcTemplate.queryForObject(
                "SELECT status FROM outbox_events WHERE id = ?",
                String.class,
                eventId
        );

        Timestamp actualPublishedAt = jdbcTemplate.queryForObject(
                "SELECT published_at FROM outbox_events WHERE id = ?",
                Timestamp.class,
                eventId
        );

        UUID actualLockToken = jdbcTemplate.queryForObject(
                "SELECT lock_token FROM outbox_events WHERE id = ?",
                UUID.class,
                eventId
        );

        Timestamp actualLockedUntil = jdbcTemplate.queryForObject(
                "SELECT locked_until FROM outbox_events WHERE id = ?",
                Timestamp.class,
                eventId
        );

        assertThat(status).isEqualTo("PUBLISHED");
        assertThat(actualPublishedAt.toInstant()).isEqualTo(publishedAt);
        assertThat(actualLockToken).isNull();
        assertThat(actualLockedUntil).isNull();
    }

    // тест возврата события на повторную отправку
    @Test
    void markFailed_shouldReturnEventToPendingWhenLockTokenMatches() {
        UUID eventId = UUID.randomUUID();
        UUID aggregateId = UUID.randomUUID();
        Instant now = Instant.parse("2026-01-01T10:00:00Z");
        Instant lockedUntil = now.plusSeconds(60);
        Instant nextAttemptAt = now.plusSeconds(30);
        String error = "Kafka unavailable";

        insertPendingEvent(eventId, aggregateId, now, now);

        List<ReservedOutboxEvent> reservedEvents =
                adapter.reservePending(now, lockedUntil, 10);

        ReservedOutboxEvent reserved = reservedEvents.getFirst();

        boolean result = adapter.markFailed(
                eventId,
                reserved.lockToken(),
                nextAttemptAt,
                error
        );

        assertThat(result).isTrue();

        String status = jdbcTemplate.queryForObject(
                "SELECT status FROM outbox_events WHERE id = ?",
                String.class,
                eventId
        );

        Integer attempts = jdbcTemplate.queryForObject(
                "SELECT attempts FROM outbox_events WHERE id = ?",
                Integer.class,
                eventId
        );

        Timestamp actualNextAttemptAt = jdbcTemplate.queryForObject(
                "SELECT next_attempt_at FROM outbox_events WHERE id = ?",
                Timestamp.class,
                eventId
        );

        String actualError = jdbcTemplate.queryForObject(
                "SELECT last_error FROM outbox_events WHERE id = ?",
                String.class,
                eventId
        );

        UUID actualLockToken = jdbcTemplate.queryForObject(
                "SELECT lock_token FROM outbox_events WHERE id = ?",
                UUID.class,
                eventId
        );

        Timestamp actualLockedUntil = jdbcTemplate.queryForObject(
                "SELECT locked_until FROM outbox_events WHERE id = ?",
                Timestamp.class,
                eventId
        );

        assertThat(status).isEqualTo("PENDING");
        assertThat(attempts).isEqualTo(1);
        assertThat(actualNextAttemptAt.toInstant()).isEqualTo(nextAttemptAt);
        assertThat(actualError).isEqualTo(error);
        assertThat(actualLockToken).isNull();
        assertThat(actualLockedUntil).isNull();
    }

    // тест защиты от устаревшего токена
    @Test
    void markPublishedAndMarkFailed_shouldRejectStaleLockToken() {
        UUID eventId = UUID.randomUUID();
        UUID aggregateId = UUID.randomUUID();
        Instant now = Instant.parse("2026-01-01T10:00:00Z");
        Instant lockedUntil = now.plusSeconds(60);

        insertPendingEvent(eventId, aggregateId, now, now);

        List<ReservedOutboxEvent> reservedEvents =
                adapter.reservePending(now, lockedUntil, 10);

        ReservedOutboxEvent reserved = reservedEvents.getFirst();

        UUID staleLockToken = UUID.randomUUID();

        boolean published = adapter.markPublished(
                eventId,
                staleLockToken,
                now.plusSeconds(10)
        );

        boolean failed = adapter.markFailed(
                eventId,
                staleLockToken,
                now.plusSeconds(30),
                "Kafka unavailable"
        );

        assertThat(published).isFalse();
        assertThat(failed).isFalse();

        String status = jdbcTemplate.queryForObject(
                "SELECT status FROM outbox_events WHERE id = ?",
                String.class,
                eventId
        );

        Integer attempts = jdbcTemplate.queryForObject(
                "SELECT attempts FROM outbox_events WHERE id = ?",
                Integer.class,
                eventId
        );

        UUID actualLockToken = jdbcTemplate.queryForObject(
                "SELECT lock_token FROM outbox_events WHERE id = ?",
                UUID.class,
                eventId
        );

        assertThat(status).isEqualTo("PROCESSING");
        assertThat(attempts).isZero();
        assertThat(actualLockToken).isEqualTo(reserved.lockToken());
    }

    @Test
    void reservePending_shouldReReserveEventAfterLeaseExpiration() {
        Instant now = Instant.now().truncatedTo(ChronoUnit.MICROS);

        UUID eventId = UUID.randomUUID();
        UUID aggregateId = UUID.randomUUID();

        Instant firstLeaseUntil = now.plusSeconds(60);
        Instant secondLeaseUntil = now.plusSeconds(120);

        insertPendingEvent(
                eventId,
                aggregateId,
                now.minusSeconds(1),
                now.minusSeconds(10)
        );

        List<ReservedOutboxEvent> firstReservation =
                adapter.reservePending(now, firstLeaseUntil, 10);

        List<ReservedOutboxEvent> secondReservation =
                adapter.reservePending(firstLeaseUntil, secondLeaseUntil, 10);

        assertThat(firstReservation).hasSize(1);
        assertThat(secondReservation).hasSize(1);

        ReservedOutboxEvent firstEvent = firstReservation.get(0);
        ReservedOutboxEvent secondEvent = secondReservation.get(0);

        assertThat(secondEvent.id()).isEqualTo(eventId);
        assertThat(secondEvent.aggregateId()).isEqualTo(aggregateId);

        assertThat(secondEvent.lockToken())
                .isNotEqualTo(firstEvent.lockToken());

        String status = jdbcTemplate.queryForObject(
                "SELECT status FROM outbox_events WHERE id = ?",
                String.class,
                eventId
        );

        Timestamp lockedUntil = jdbcTemplate.queryForObject(
                "SELECT locked_until FROM outbox_events WHERE id = ?",
                Timestamp.class,
                eventId
        );

        UUID lockToken = jdbcTemplate.queryForObject(
                "SELECT lock_token FROM outbox_events WHERE id = ?",
                UUID.class,
                eventId
        );

        assertThat(status).isEqualTo("PROCESSING");
        assertThat(lockedUntil.toInstant()).isEqualTo(secondLeaseUntil);
        assertThat(lockToken).isEqualTo(secondEvent.lockToken());
    }

    @Test
    void markPublished_shouldRejectOldLockTokenAfterReReservation() {
        Instant now = Instant.now().truncatedTo(ChronoUnit.MICROS);

        UUID eventId = UUID.randomUUID();
        UUID aggregateId = UUID.randomUUID();

        Instant firstLeaseUntil = now.plusSeconds(60);
        Instant secondLeaseUntil = now.plusSeconds(120);
        Instant publishedAt = secondLeaseUntil.plusSeconds(1);

        insertPendingEvent(
                eventId,
                aggregateId,
                now.minusSeconds(1),
                now.minusSeconds(10)
        );

        List<ReservedOutboxEvent> firstReservation =
                adapter.reservePending(now, firstLeaseUntil, 10);

        assertThat(firstReservation).hasSize(1);

        UUID firstLockToken = firstReservation.get(0).lockToken();

        List<ReservedOutboxEvent> secondReservation =
                adapter.reservePending(firstLeaseUntil, secondLeaseUntil, 10);

        assertThat(secondReservation).hasSize(1);

        UUID secondLockToken = secondReservation.get(0).lockToken();

        assertThat(secondLockToken).isNotEqualTo(firstLockToken);

        boolean oldPublisherResult =
                adapter.markPublished(eventId, firstLockToken, publishedAt);

        boolean newPublisherResult =
                adapter.markPublished(eventId, secondLockToken, publishedAt);

        assertThat(oldPublisherResult).isFalse();
        assertThat(newPublisherResult).isTrue();

        String status = jdbcTemplate.queryForObject(
                "SELECT status FROM outbox_events WHERE id = ?",
                String.class,
                eventId
        );

        UUID lockToken = jdbcTemplate.queryForObject(
                "SELECT lock_token FROM outbox_events WHERE id = ?",
                UUID.class,
                eventId
        );

        Timestamp actualPublishedAt = jdbcTemplate.queryForObject(
                "SELECT published_at FROM outbox_events WHERE id = ?",
                Timestamp.class,
                eventId
        );

        assertThat(status).isEqualTo("PUBLISHED");
        assertThat(lockToken).isNull();
        assertThat(actualPublishedAt.toInstant()).isEqualTo(publishedAt);
    }

    // конкурентный доступ к Outbox
    @Test
    void reservePending_shouldSkipLockedEventsWhenAnotherTransactionReserves() throws Exception {
        Instant now = Instant.now().truncatedTo(ChronoUnit.MICROS);
        Instant lockedUntil = now.plusSeconds(60);

        UUID firstEventId = UUID.randomUUID();
        UUID secondEventId = UUID.randomUUID();

        insertPendingEvent(
                firstEventId,
                UUID.randomUUID(),
                now.minusSeconds(10),
                now.minusSeconds(10)
        );

        insertPendingEvent(
                secondEventId,
                UUID.randomUUID(),
                now.minusSeconds(10),
                now.minusSeconds(5)
        );

        CountDownLatch firstTransactionReserved = new CountDownLatch(1);
        CountDownLatch releaseFirstTransaction = new CountDownLatch(1);

        ExecutorService executor = Executors.newFixedThreadPool(2);

        try {
            Future<List<ReservedOutboxEvent>> firstFuture = executor.submit(() -> {
                TransactionTemplate transactionTemplate =
                        new TransactionTemplate(transactionManager);

                return transactionTemplate.execute(status -> {
                    List<ReservedOutboxEvent> reserved =
                            adapter.reservePending(now, lockedUntil, 1);

                    firstTransactionReserved.countDown();

                    awaitLatch(releaseFirstTransaction);

                    return reserved;
                });
            });

            assertThat(firstTransactionReserved.await(5, TimeUnit.SECONDS))
                    .as("Первая транзакция должна зарезервировать событие")
                    .isTrue();

            Future<List<ReservedOutboxEvent>> secondFuture = executor.submit(() -> {
                TransactionTemplate transactionTemplate =
                        new TransactionTemplate(transactionManager);

                return transactionTemplate.execute(status ->
                        adapter.reservePending(now, lockedUntil, 1)
                );
            });

            List<ReservedOutboxEvent> secondReserved =
                    secondFuture.get(5, TimeUnit.SECONDS);

            assertThat(secondReserved)
                    .hasSize(1);

            assertThat(secondReserved.getFirst().id())
                    .isEqualTo(secondEventId);

            releaseFirstTransaction.countDown();

            List<ReservedOutboxEvent> firstReserved =
                    firstFuture.get(5, TimeUnit.SECONDS);

            assertThat(firstReserved)
                    .hasSize(1);

            assertThat(firstReserved.getFirst().id())
                    .isEqualTo(firstEventId);

            assertThat(firstReserved.getFirst().id())
                    .isNotEqualTo(secondReserved.getFirst().id());

        } finally {
            releaseFirstTransaction.countDown();
            executor.shutdownNow();
        }
    }

    private void awaitLatch(CountDownLatch latch) {
        try {
            if (!latch.await(5, TimeUnit.SECONDS)) {
                throw new IllegalStateException(
                        "Timed out waiting for the latch"
                );
            }
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(
                    "Thread was interrupted while waiting for the latch",
                    exception
            );
        }
    }
}