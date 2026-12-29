package com.iedev.flowmanager.adapter.out.persistence.adapter;

import com.iedev.flowmanager.application.model.ReservedStorageCleanupItem;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

@Testcontainers
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(StorageCleanupPersistenceAdapter.class)
@org.springframework.transaction.annotation.Transactional(
        propagation = org.springframework.transaction.annotation.Propagation.NOT_SUPPORTED
)
class StorageCleanupPersistenceAdapterTest {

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
    private StorageCleanupPersistenceAdapter adapter;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @BeforeEach
    void cleanDatabase() {
        jdbcTemplate.update("DELETE FROM storage_cleanup_items");
    }

    @Test
    void enqueue_shouldInsertNewItem() {
        String bucket = "uploads";
        String objectKey = "source/test.pdf";
        Instant createdAt = now();

        boolean inserted = adapter.enqueue(bucket, objectKey, createdAt);

        assertTrue(inserted);

        Integer count = jdbcTemplate.queryForObject(
                """
                SELECT COUNT(*)
                FROM storage_cleanup_items
                WHERE bucket = ? AND object_key = ?
                """,
                Integer.class,
                bucket,
                objectKey
        );

        assertEquals(1, count);

        String status = jdbcTemplate.queryForObject(
                """
                SELECT status
                FROM storage_cleanup_items
                WHERE bucket = ? AND object_key = ?
                """,
                String.class,
                bucket,
                objectKey
        );

        assertEquals("PENDING", status);
    }

    @Test
    void enqueue_shouldIgnoreDuplicateItem() {
        String bucket = "uploads";
        String objectKey = "source/test.pdf";

        assertTrue(adapter.enqueue(bucket, objectKey, now()));
        assertFalse(adapter.enqueue(bucket, objectKey, now()));

        Integer count = jdbcTemplate.queryForObject(
                """
                SELECT COUNT(*)
                FROM storage_cleanup_items
                WHERE bucket = ? AND object_key = ?
                """,
                Integer.class,
                bucket,
                objectKey
        );

        assertEquals(1, count);
    }

    @Test
    void reservePending_shouldReserveAvailableItems() {
        String bucket = "uploads";
        String objectKey = "source/test.pdf";
        Instant currentTime = now();

        assertTrue(adapter.enqueue(bucket, objectKey, currentTime));

        Instant lockedUntil = currentTime.plus(5, ChronoUnit.MINUTES);

        List<ReservedStorageCleanupItem> reservedItems =
                adapter.reservePending(currentTime, lockedUntil, 10);

        assertEquals(1, reservedItems.size());

        ReservedStorageCleanupItem reserved = reservedItems.getFirst();

        assertEquals(bucket, reserved.bucket());
        assertEquals(objectKey, reserved.objectKey());
        assertNotNull(reserved.id());
        assertNotNull(reserved.lockToken());

        String status = jdbcTemplate.queryForObject(
                "SELECT status FROM storage_cleanup_items WHERE id = ?",
                String.class,
                reserved.id()
        );

        assertEquals("PROCESSING", status);

        UUID savedLockToken = jdbcTemplate.queryForObject(
                "SELECT lock_token FROM storage_cleanup_items WHERE id = ?",
                UUID.class,
                reserved.id()
        );

        assertEquals(reserved.lockToken(), savedLockToken);

        Instant savedLockedUntil = jdbcTemplate.queryForObject(
                "SELECT locked_until FROM storage_cleanup_items WHERE id = ?",
                java.sql.Timestamp.class,
                reserved.id()
        ).toInstant();

        assertEquals(lockedUntil, savedLockedUntil);
    }

    @Test
    void reservePending_shouldReturnEmptyWhenNoItemsAreAvailable() {
        Instant currentTime = now();

        assertTrue(adapter.enqueue(
                "uploads",
                "source/future.pdf",
                currentTime.plus(10, ChronoUnit.MINUTES)
        ));

        List<ReservedStorageCleanupItem> reservedItems =
                adapter.reservePending(
                        currentTime,
                        currentTime.plus(5, ChronoUnit.MINUTES),
                        10
                );

        assertTrue(reservedItems.isEmpty());
    }

    @Test
    void reservePending_shouldReReserveItemWhenLeaseExpires() {
        Instant currentTime = now();

        assertTrue(adapter.enqueue(
                "uploads",
                "source/test.pdf",
                currentTime
        ));

        List<ReservedStorageCleanupItem> firstReservation =
                adapter.reservePending(
                        currentTime,
                        currentTime.plus(5, ChronoUnit.MINUTES),
                        10
                );

        assertEquals(1, firstReservation.size());

        ReservedStorageCleanupItem first = firstReservation.getFirst();

        Instant retryTime = currentTime.plus(6, ChronoUnit.MINUTES);

        List<ReservedStorageCleanupItem> secondReservation =
                adapter.reservePending(
                        retryTime,
                        retryTime.plus(5, ChronoUnit.MINUTES),
                        10
                );

        assertEquals(1, secondReservation.size());

        ReservedStorageCleanupItem second = secondReservation.getFirst();

        assertEquals(first.id(), second.id());
        assertNotEquals(first.lockToken(), second.lockToken());
    }

    @Test
    void markDeleted_shouldUpdateItemWithMatchingToken() {
        ReservedStorageCleanupItem item = reserveOneItem();

        Instant deletedAt = now();

        boolean updated = adapter.markDeleted(
                item.id(),
                item.lockToken(),
                deletedAt
        );

        assertTrue(updated);

        assertEquals(
                "DELETED",
                getStatus(item.id())
        );

        assertNull(getLockToken(item.id()));

        Instant savedDeletedAt = jdbcTemplate.queryForObject(
                "SELECT deleted_at FROM storage_cleanup_items WHERE id = ?",
                java.sql.Timestamp.class,
                item.id()
        ).toInstant();

        assertEquals(deletedAt, savedDeletedAt);

        String lastError = jdbcTemplate.queryForObject(
                "SELECT last_error FROM storage_cleanup_items WHERE id = ?",
                String.class,
                item.id()
        );

        assertNull(lastError);
    }

    @Test
    void markDeleted_shouldRejectStaleLockToken() {
        ReservedStorageCleanupItem item = reserveOneItem();

        boolean updated = adapter.markDeleted(
                item.id(),
                UUID.randomUUID(),
                now()
        );

        assertFalse(updated);
        assertEquals("PROCESSING", getStatus(item.id()));
        assertEquals(item.lockToken(), getLockToken(item.id()));
    }

    @Test
    void markFailed_shouldUpdateItemWithMatchingToken() {
        ReservedStorageCleanupItem item = reserveOneItem();

        Instant nextAttemptAt = now().plus(30, ChronoUnit.SECONDS);
        String error = "Storage unavailable";

        boolean updated = adapter.markFailed(
                item.id(),
                item.lockToken(),
                nextAttemptAt,
                error
        );

        assertTrue(updated);

        assertEquals("PENDING", getStatus(item.id()));
        assertNull(getLockToken(item.id()));

        Integer attempts = jdbcTemplate.queryForObject(
                "SELECT attempts FROM storage_cleanup_items WHERE id = ?",
                Integer.class,
                item.id()
        );

        assertEquals(1, attempts);

        Instant savedNextAttemptAt = jdbcTemplate.queryForObject(
                "SELECT next_attempt_at FROM storage_cleanup_items WHERE id = ?",
                java.sql.Timestamp.class,
                item.id()
        ).toInstant();

        assertEquals(nextAttemptAt, savedNextAttemptAt);

        String savedError = jdbcTemplate.queryForObject(
                "SELECT last_error FROM storage_cleanup_items WHERE id = ?",
                String.class,
                item.id()
        );

        assertEquals(error, savedError);
    }

    @Test
    void markFailed_shouldRejectStaleLockToken() {
        ReservedStorageCleanupItem item = reserveOneItem();

        boolean updated = adapter.markFailed(
                item.id(),
                UUID.randomUUID(),
                now().plus(30, ChronoUnit.SECONDS),
                "Storage unavailable"
        );

        assertFalse(updated);

        assertEquals("PROCESSING", getStatus(item.id()));
        assertEquals(item.lockToken(), getLockToken(item.id()));

        Integer attempts = jdbcTemplate.queryForObject(
                "SELECT attempts FROM storage_cleanup_items WHERE id = ?",
                Integer.class,
                item.id()
        );

        assertEquals(0, attempts);
    }

    /**
     * Проверяет, что два параллельных обработчика не резервируют одну запись.
     *
     * Первая транзакция удерживает блокировку после резервирования.
     * Вторая транзакция должна пропустить заблокированную запись
     * благодаря FOR UPDATE SKIP LOCKED и получить другую.
     */
    @Test
    void reservePending_shouldAllowConcurrentReservations() throws Exception {
        Instant currentTime = now();

        assertTrue(adapter.enqueue(
                "uploads",
                "source/first.pdf",
                currentTime
        ));

        assertTrue(adapter.enqueue(
                "uploads",
                "source/second.pdf",
                currentTime
        ));

        CountDownLatch firstReserved = new CountDownLatch(1);
        CountDownLatch releaseFirst = new CountDownLatch(1);

        ExecutorService executor = Executors.newFixedThreadPool(2);

        try {
            TransactionTemplate firstTransaction =
                    new TransactionTemplate(transactionManager);

            firstTransaction.setPropagationBehavior(
                    TransactionDefinition.PROPAGATION_REQUIRES_NEW
            );

            TransactionTemplate secondTransaction =
                    new TransactionTemplate(transactionManager);

            secondTransaction.setPropagationBehavior(
                    TransactionDefinition.PROPAGATION_REQUIRES_NEW
            );

            Future<List<ReservedStorageCleanupItem>> firstFuture =
                    executor.submit(() -> firstTransaction.execute(status -> {
                        List<ReservedStorageCleanupItem> items =
                                adapter.reservePending(
                                        currentTime,
                                        currentTime.plus(5, ChronoUnit.MINUTES),
                                        1
                                );

                        firstReserved.countDown();

                        try {
                            if (!releaseFirst.await(5, TimeUnit.SECONDS)) {
                                throw new IllegalStateException(
                                        "Timed out waiting to release first transaction"
                                );
                            }
                        } catch (InterruptedException exception) {
                            Thread.currentThread().interrupt();
                            throw new IllegalStateException(exception);
                        }

                        return items;
                    }));

            assertTrue(firstReserved.await(5, TimeUnit.SECONDS));

            Future<List<ReservedStorageCleanupItem>> secondFuture =
                    executor.submit(() -> secondTransaction.execute(status ->
                            adapter.reservePending(
                                    currentTime,
                                    currentTime.plus(5, ChronoUnit.MINUTES),
                                    1
                            )
                    ));

            List<ReservedStorageCleanupItem> secondItems =
                    secondFuture.get(5, TimeUnit.SECONDS);

            releaseFirst.countDown();

            List<ReservedStorageCleanupItem> firstItems =
                    firstFuture.get(5, TimeUnit.SECONDS);

            assertNotNull(firstItems);
            assertNotNull(secondItems);

            assertEquals(1, firstItems.size());
            assertEquals(1, secondItems.size());

            assertNotEquals(
                    firstItems.getFirst().id(),
                    secondItems.getFirst().id()
            );

        } finally {
            releaseFirst.countDown();
            executor.shutdownNow();
        }
    }

    private ReservedStorageCleanupItem reserveOneItem() {
        Instant currentTime = now();

        assertTrue(adapter.enqueue(
                "uploads",
                "source/" + UUID.randomUUID() + ".pdf",
                currentTime
        ));

        List<ReservedStorageCleanupItem> items =
                adapter.reservePending(
                        currentTime,
                        currentTime.plus(5, ChronoUnit.MINUTES),
                        10
                );

        assertEquals(1, items.size());

        return items.getFirst();
    }

    private String getStatus(UUID id) {
        return jdbcTemplate.queryForObject(
                "SELECT status FROM storage_cleanup_items WHERE id = ?",
                String.class,
                id
        );
    }

    private UUID getLockToken(UUID id) {
        return jdbcTemplate.queryForObject(
                "SELECT lock_token FROM storage_cleanup_items WHERE id = ?",
                UUID.class,
                id
        );
    }

    private Instant now() {
        return Instant.now().truncatedTo(ChronoUnit.MICROS);
    }
}