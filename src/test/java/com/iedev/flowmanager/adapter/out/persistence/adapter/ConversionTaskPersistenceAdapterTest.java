package com.iedev.flowmanager.adapter.out.persistence.adapter;

import com.iedev.flowmanager.domain.model.ConversionStatus;
import com.iedev.flowmanager.domain.model.ConversionTask;
import com.iedev.flowmanager.domain.model.StorageObjectReference;
import com.iedev.flowmanager.domain.model.TaskError;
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
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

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
import java.util.function.IntFunction;

import static org.junit.jupiter.api.Assertions.*;

@Testcontainers
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(ConversionTaskPersistenceAdapter.class)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class ConversionTaskPersistenceAdapterTest {

    @Container
    static final PostgreSQLContainer<?> POSTGRES =
            new PostgreSQLContainer<>("postgres:16-alpine");

    @DynamicPropertySource
    static void configureProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
        registry.add("spring.datasource.driver-class-name", POSTGRES::getDriverClassName);
    }

    @Autowired
    private ConversionTaskPersistenceAdapter adapter;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @BeforeEach
    void cleanDatabase() {
        jdbcTemplate.update("DELETE FROM conversion_tasks");
    }

    @Test
    void save_shouldPersistProcessingTask() {
        UUID id = UUID.randomUUID();
        UUID requestEventId = UUID.randomUUID();
        Instant createdAt = Instant.now().truncatedTo(ChronoUnit.MICROS);
        Instant publishedAt = createdAt.plusSeconds(10);

        StorageObjectReference source = new StorageObjectReference(
                "source-bucket",
                "source/file.txt",
                "file.txt"
        );

        ConversionTask task = ConversionTask.restore(
                id,
                source,
                requestEventId,
                createdAt,
                ConversionStatus.PROCESSING,
                publishedAt,
                null,
                null,
                null,
                null
        );

        adapter.save(task);

        Integer count = jdbcTemplate.queryForObject("""
                SELECT COUNT(*)
                FROM conversion_tasks
                WHERE id = ?
                  AND status = 'PROCESSING'
                  AND source_bucket = ?
                  AND source_object_key = ?
                  AND source_file_name = ?
                  AND request_event_id = ?
                  AND request_published_at = ?
                  AND result_bucket IS NULL
                  AND completed_at IS NULL
                  AND expires_at IS NULL
                  AND error_code IS NULL
                  AND error_message IS NULL
                """,
                Integer.class,
                id,
                "source-bucket",
                "source/file.txt",
                "file.txt",
                requestEventId,
                Timestamp.from(publishedAt)
        );

        assertEquals(1, count);
    }

    @Test
    void save_shouldPersistCompletedTaskWithResultObject() {
        UUID id = UUID.randomUUID();
        UUID requestEventId = UUID.randomUUID();
        Instant createdAt = Instant.now().truncatedTo(ChronoUnit.MICROS);
        Instant completedAt = createdAt.plusSeconds(60);
        Instant expiresAt = completedAt.plus(7, ChronoUnit.DAYS);

        StorageObjectReference source = new StorageObjectReference(
                "source-bucket",
                "source/file.txt",
                "file.txt"
        );

        StorageObjectReference result = new StorageObjectReference(
                "result-bucket",
                "result/file.pdf",
                "file.pdf"
        );

        ConversionTask task = ConversionTask.restore(
                id,
                source,
                requestEventId,
                createdAt,
                ConversionStatus.COMPLETED,
                createdAt.plusSeconds(5),
                result,
                completedAt,
                null,
                expiresAt
        );

        adapter.save(task);

        Integer count = jdbcTemplate.queryForObject("""
                SELECT COUNT(*)
                FROM conversion_tasks
                WHERE id = ?
                  AND status = 'COMPLETED'
                  AND result_bucket = ?
                  AND result_object_key = ?
                  AND result_file_name = ?
                  AND completed_at = ?
                  AND expires_at = ?
                """,
                Integer.class,
                id,
                "result-bucket",
                "result/file.pdf",
                "file.pdf",
                Timestamp.from(completedAt),
                Timestamp.from(expiresAt)
        );

        assertEquals(1, count);
    }

    @Test
    void save_shouldPersistFailedTaskWithError() {
        UUID id = UUID.randomUUID();
        UUID requestEventId = UUID.randomUUID();
        Instant createdAt = Instant.now().truncatedTo(ChronoUnit.MICROS);
        Instant completedAt = createdAt.plusSeconds(60);
        Instant expiresAt = completedAt.plus(7, ChronoUnit.DAYS);

        ConversionTask task = ConversionTask.restore(
                id,
                new StorageObjectReference(
                        "source-bucket",
                        "source/file.txt",
                        "file.txt"
                ),
                requestEventId,
                createdAt,
                ConversionStatus.FAILED,
                createdAt.plusSeconds(5),
                null,
                completedAt,
                new TaskError("CONVERSION_FAILED", "Conversion failed"),
                expiresAt
        );

        adapter.save(task);

        Integer count = jdbcTemplate.queryForObject("""
                SELECT COUNT(*)
                FROM conversion_tasks
                WHERE id = ?
                  AND status = 'FAILED'
                  AND error_code = ?
                  AND error_message = ?
                  AND completed_at = ?
                  AND expires_at = ?
                  AND result_bucket IS NULL
                """,
                Integer.class,
                id,
                "CONVERSION_FAILED",
                "Conversion failed",
                Timestamp.from(completedAt),
                Timestamp.from(expiresAt)
        );

        assertEquals(1, count);
    }

    @Test
    void findById_shouldReturnDomainTaskWhenTaskExists() {
        UUID id = UUID.randomUUID();
        UUID requestEventId = UUID.randomUUID();
        Instant createdAt = Instant.now().truncatedTo(ChronoUnit.MICROS);
        Instant publishedAt = createdAt.plusSeconds(5);

        insertProcessingTask(id, requestEventId, createdAt, publishedAt);

        ConversionTask result = adapter.findById(id).orElseThrow();

        assertAll(
                () -> assertEquals(id, result.getId()),
                () -> assertEquals(requestEventId, result.getRequestEventId()),
                () -> assertEquals(ConversionStatus.PROCESSING, result.getStatus()),
                () -> assertEquals(createdAt, result.getCreatedAt()),
                () -> assertEquals(publishedAt, result.getRequestPublishedAt()),
                () -> assertEquals("source-bucket", result.getSourceObject().bucket()),
                () -> assertEquals("source/file.txt", result.getSourceObject().objectKey()),
                () -> assertEquals("file.txt", result.getSourceObject().fileName()),
                () -> assertNull(result.getResultObject()),
                () -> assertNull(result.getError())
        );
    }

    @Test
    void findById_shouldReturnEmptyWhenTaskDoesNotExist() {
        assertTrue(adapter.findById(UUID.randomUUID()).isEmpty());
    }

    @Test
    void findByRequestEventId_shouldReturnMatchingTask() {
        UUID id = UUID.randomUUID();
        UUID requestEventId = UUID.randomUUID();
        Instant createdAt = Instant.now().truncatedTo(ChronoUnit.MICROS);
        Instant completedAt = createdAt.plusSeconds(60);
        Instant expiresAt = completedAt.plus(7, ChronoUnit.DAYS);

        insertCompletedTask(
                id,
                requestEventId,
                createdAt,
                completedAt,
                expiresAt
        );

        ConversionTask result = new TransactionTemplate(transactionManager)
                .execute(status ->
                        adapter.findByRequestEventId(requestEventId).orElseThrow()
                );

        assertNotNull(result);

        assertAll(
                () -> assertEquals(id, result.getId()),
                () -> assertEquals(requestEventId, result.getRequestEventId()),
                () -> assertEquals(ConversionStatus.COMPLETED, result.getStatus()),
                () -> assertNotNull(result.getResultObject()),
                () -> assertEquals("result-bucket", result.getResultObject().bucket()),
                () -> assertEquals("result/file.pdf", result.getResultObject().objectKey()),
                () -> assertEquals("file.pdf", result.getResultObject().fileName()),
                () -> assertEquals(completedAt, result.getCompletedAt()),
                () -> assertEquals(expiresAt, result.getExpiresAt())
        );
    }

    @Test
    void findByRequestEventId_shouldReturnEmptyWhenTaskDoesNotExist() {
        UUID requestEventId = UUID.randomUUID();

        Boolean result = new TransactionTemplate(transactionManager)
                .execute(status ->
                        adapter.findByRequestEventId(requestEventId).isEmpty()
                );

        assertEquals(Boolean.TRUE, result);
    }

    @Test
    void findByIdForUpdate_shouldReturnMatchingTask() {
        UUID id = UUID.randomUUID();
        UUID requestEventId = UUID.randomUUID();
        Instant createdAt = Instant.now().truncatedTo(ChronoUnit.MICROS);

        insertProcessingTask(
                id,
                requestEventId,
                createdAt,
                createdAt.plusSeconds(5)
        );

        ConversionTask result = new TransactionTemplate(transactionManager)
                .execute(status -> adapter.findByIdForUpdate(id).orElseThrow());

        assertNotNull(result);
        assertEquals(id, result.getId());
        assertEquals(requestEventId, result.getRequestEventId());
    }

    @Test
    void findByIdForUpdate_shouldReturnEmptyWhenTaskDoesNotExist() {
        ConversionTask result = new TransactionTemplate(transactionManager)
                .execute(status ->
                        adapter.findByIdForUpdate(UUID.randomUUID()).orElse(null)
                );

        assertNull(result);
    }

    @Test
    void findExpiredProcessingTasks_shouldFilterSortAndApplyLimit() {
        Instant now = Instant.now().truncatedTo(ChronoUnit.MICROS);
        Instant deadline = now.minusSeconds(60);

        UUID oldestId = UUID.randomUUID();
        UUID newestId = UUID.randomUUID();

        insertProcessingTask(
                newestId,
                UUID.randomUUID(),
                now.minusSeconds(300),
                deadline
        );

        insertProcessingTask(
                oldestId,
                UUID.randomUUID(),
                now.minusSeconds(400),
                deadline.minusSeconds(10)
        );

        // Опубликована позже deadline — не должна попасть в результат.
        insertProcessingTask(
                UUID.randomUUID(),
                UUID.randomUUID(),
                now,
                deadline.plusSeconds(1)
        );

        // У PROCESSING без времени публикации задача не должна выбираться.
        insertProcessingTask(
                UUID.randomUUID(),
                UUID.randomUUID(),
                now,
                null
        );

        insertCompletedTask(
                UUID.randomUUID(),
                UUID.randomUUID(),
                now.minusSeconds(500),
                now.minusSeconds(400),
                now.plusSeconds(100)
        );

        List<ConversionTask> result =
                findExpiredProcessingTasksInTransaction(deadline, 1);

        assertEquals(1, result.size());
        assertEquals(oldestId, result.get(0).getId());
    }

    @Test
    void findExpiredProcessingTasks_shouldIncludeTaskPublishedExactlyAtDeadline() {
        Instant now = Instant.now().truncatedTo(ChronoUnit.MICROS);
        Instant deadline = now.minusSeconds(60);
        UUID id = UUID.randomUUID();

        insertProcessingTask(
                id,
                UUID.randomUUID(),
                now.minusSeconds(100),
                deadline
        );

        List<ConversionTask> result =
                findExpiredProcessingTasksInTransaction(deadline, 10);

        assertEquals(1, result.size());
        assertEquals(id, result.get(0).getId());
    }

    @Test
    void findExpiredProcessingTasks_shouldReturnEmptyWhenNoTasksMatch() {
        Instant now = Instant.now().truncatedTo(ChronoUnit.MICROS);

        insertProcessingTask(
                UUID.randomUUID(),
                UUID.randomUUID(),
                now,
                now.plusSeconds(60)
        );

        assertTrue(findExpiredProcessingTasksInTransaction(now, 10).isEmpty());
    }

    @Test
    void findExpiredCompletedTasks_shouldFilterSortAndApplyLimit() {
        Instant now = Instant.now().truncatedTo(ChronoUnit.MICROS);

        UUID oldestId = UUID.randomUUID();
        UUID newestId = UUID.randomUUID();

        insertCompletedTask(
                newestId,
                UUID.randomUUID(),
                now.minusSeconds(500),
                now.minusSeconds(400),
                now.minusSeconds(100)
        );

        insertFailedTask(
                oldestId,
                UUID.randomUUID(),
                now.minusSeconds(600),
                now.minusSeconds(500),
                now.minusSeconds(200)
        );

        // expires_at позже now — не должна попасть в результат.
        insertCompletedTask(
                UUID.randomUUID(),
                UUID.randomUUID(),
                now.minusSeconds(300),
                now.minusSeconds(200),
                now.plusSeconds(1)
        );

        // PROCESSING не должна попадать в выборку.
        insertProcessingTask(
                UUID.randomUUID(),
                UUID.randomUUID(),
                now.minusSeconds(700),
                now.minusSeconds(600)
        );

        List<ConversionTask> result =
                findExpiredCompletedTasksInTransaction(now, 1);

        assertEquals(1, result.size());
        assertEquals(oldestId, result.get(0).getId());
        assertEquals(ConversionStatus.FAILED, result.get(0).getStatus());
    }

    @Test
    void findExpiredCompletedTasks_shouldIncludeTaskExpiredExactlyAtNow() {
        Instant now = Instant.now().truncatedTo(ChronoUnit.MICROS);
        UUID id = UUID.randomUUID();

        insertCompletedTask(
                id,
                UUID.randomUUID(),
                now.minusSeconds(300),
                now.minusSeconds(200),
                now
        );

        List<ConversionTask> result =
                findExpiredCompletedTasksInTransaction(now, 10);

        assertEquals(1, result.size());
        assertEquals(id, result.get(0).getId());
    }

    @Test
    void findExpiredCompletedTasks_shouldReturnEmptyWhenNoTasksMatch() {
        Instant now = Instant.now().truncatedTo(ChronoUnit.MICROS);

        insertCompletedTask(
                UUID.randomUUID(),
                UUID.randomUUID(),
                now.minusSeconds(300),
                now.minusSeconds(200),
                now.plusSeconds(60)
        );

        assertTrue(findExpiredCompletedTasksInTransaction(now, 10).isEmpty());
    }

    @Test
    void findExpiredProcessingTasks_shouldSkipRowsLockedByAnotherTransaction()
            throws Exception {

        Instant now = Instant.now().truncatedTo(ChronoUnit.MICROS);
        Instant deadline = now.minusSeconds(60);

        UUID firstId = UUID.randomUUID();
        UUID secondId = UUID.randomUUID();

        insertProcessingTask(
                firstId,
                UUID.randomUUID(),
                now.minusSeconds(300),
                deadline.minusSeconds(10)
        );

        insertProcessingTask(
                secondId,
                UUID.randomUUID(),
                now.minusSeconds(200),
                deadline
        );

        assertSkipLockedBehavior(
                limit -> adapter.findExpiredProcessingTasks(deadline, limit),
                firstId,
                secondId
        );
    }

    @Test
    void findExpiredCompletedTasks_shouldSkipRowsLockedByAnotherTransaction()
            throws Exception {

        Instant now = Instant.now().truncatedTo(ChronoUnit.MICROS);

        UUID firstId = UUID.randomUUID();
        UUID secondId = UUID.randomUUID();

        insertCompletedTask(
                firstId,
                UUID.randomUUID(),
                now.minusSeconds(500),
                now.minusSeconds(400),
                now.minusSeconds(200)
        );

        insertFailedTask(
                secondId,
                UUID.randomUUID(),
                now.minusSeconds(400),
                now.minusSeconds(300),
                now.minusSeconds(100)
        );

        assertSkipLockedBehavior(
                limit -> adapter.findExpiredCompletedTasks(now, limit),
                firstId,
                secondId
        );
    }

    @Test
    void deleteById_shouldRemoveTask() {
        UUID id = UUID.randomUUID();
        Instant now = Instant.now().truncatedTo(ChronoUnit.MICROS);

        insertProcessingTask(
                id,
                UUID.randomUUID(),
                now,
                now
        );

        adapter.deleteById(id);

        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM conversion_tasks WHERE id = ?",
                Integer.class,
                id
        );

        assertEquals(0, count);
    }

    /**
     * Проверяет, что PostgreSQL SKIP LOCKED позволяет второй транзакции
     * выбрать следующую доступную запись, пока первая удерживает блокировку.
     *
     * <p>Обе транзакции независимы. Первая удерживает row lock до сигнала
     * releaseFirstTransaction, вторая выполняет тот же запрос с LIMIT 1.
     */
    private void assertSkipLockedBehavior(
            IntFunction<List<ConversionTask>> query,
            UUID firstId,
            UUID secondId
    ) throws Exception {

        CountDownLatch firstTransactionLocked = new CountDownLatch(1);
        CountDownLatch releaseFirstTransaction = new CountDownLatch(1);

        ExecutorService executor = Executors.newSingleThreadExecutor();

        try {
            Future<UUID> firstTransaction = executor.submit(() ->
                    new TransactionTemplate(transactionManager).execute(status -> {
                        List<ConversionTask> tasks = query.apply(1);

                        assertEquals(1, tasks.size());
                        assertEquals(firstId, tasks.get(0).getId());

                        firstTransactionLocked.countDown();

                        try {
                            if (!releaseFirstTransaction.await(5, TimeUnit.SECONDS)) {
                                throw new IllegalStateException(
                                        "Timed out waiting to release first transaction"
                                );
                            }
                        } catch (InterruptedException exception) {
                            Thread.currentThread().interrupt();
                            throw new IllegalStateException(exception);
                        }

                        return tasks.get(0).getId();
                    })
            );

            assertTrue(
                    firstTransactionLocked.await(5, TimeUnit.SECONDS),
                    "First transaction did not acquire the row lock"
            );

            UUID secondTransactionResult =
                    new TransactionTemplate(transactionManager)
                            .execute(status -> {
                                List<ConversionTask> tasks = query.apply(1);

                                assertEquals(1, tasks.size());
                                return tasks.get(0).getId();
                            });

            assertNotNull(secondTransactionResult);
            assertNotEquals(firstId, secondTransactionResult);
            assertEquals(secondId, secondTransactionResult);

            releaseFirstTransaction.countDown();

            assertEquals(firstId, firstTransaction.get(5, TimeUnit.SECONDS));

        } finally {
            releaseFirstTransaction.countDown();
            executor.shutdownNow();
        }
    }

    private List<ConversionTask> findExpiredProcessingTasksInTransaction(
            Instant deadline,
            int limit
    ) {
        return new TransactionTemplate(transactionManager)
                .execute(status -> adapter.findExpiredProcessingTasks(deadline, limit));
    }

    private List<ConversionTask> findExpiredCompletedTasksInTransaction(
            Instant now,
            int limit
    ) {
        return new TransactionTemplate(transactionManager)
                .execute(status -> adapter.findExpiredCompletedTasks(now, limit));
    }

    private void insertProcessingTask(
            UUID id,
            UUID requestEventId,
            Instant createdAt,
            Instant requestPublishedAt
    ) {
        jdbcTemplate.update("""
                INSERT INTO conversion_tasks (
                    id,
                    status,
                    source_bucket,
                    source_object_key,
                    source_file_name,
                    request_event_id,
                    request_published_at,
                    created_at
                )
                VALUES (?, 'PROCESSING', ?, ?, ?, ?, ?, ?)
                """,
                id,
                "source-bucket",
                "source/file.txt",
                "file.txt",
                requestEventId,
                timestamp(requestPublishedAt),
                timestamp(createdAt)
        );
    }

    private void insertCompletedTask(
            UUID id,
            UUID requestEventId,
            Instant createdAt,
            Instant completedAt,
            Instant expiresAt
    ) {
        insertTerminalTask(
                id,
                requestEventId,
                "COMPLETED",
                createdAt,
                completedAt,
                expiresAt,
                null,
                null
        );
    }

    private void insertFailedTask(
            UUID id,
            UUID requestEventId,
            Instant createdAt,
            Instant completedAt,
            Instant expiresAt
    ) {
        insertTerminalTask(
                id,
                requestEventId,
                "FAILED",
                createdAt,
                completedAt,
                expiresAt,
                "CONVERSION_FAILED",
                "Conversion failed"
        );
    }

    private void insertTerminalTask(
            UUID id,
            UUID requestEventId,
            String status,
            Instant createdAt,
            Instant completedAt,
            Instant expiresAt,
            String errorCode,
            String errorMessage
    ) {
        jdbcTemplate.update("""
                INSERT INTO conversion_tasks (
                    id,
                    status,
                    source_bucket,
                    source_object_key,
                    source_file_name,
                    request_event_id,
                    created_at,
                    completed_at,
                    expires_at,
                    result_bucket,
                    result_object_key,
                    result_file_name,
                    error_code,
                    error_message
                )
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """,
                id,
                status,
                "source-bucket",
                "source/file.txt",
                "file.txt",
                requestEventId,
                timestamp(createdAt),
                timestamp(completedAt),
                timestamp(expiresAt),
                "COMPLETED".equals(status) ? "result-bucket" : null,
                "COMPLETED".equals(status) ? "result/file.pdf" : null,
                "COMPLETED".equals(status) ? "file.pdf" : null,
                errorCode,
                errorMessage
        );
    }

    private Timestamp timestamp(Instant instant) {
        return instant == null ? null : Timestamp.from(instant);
    }
}