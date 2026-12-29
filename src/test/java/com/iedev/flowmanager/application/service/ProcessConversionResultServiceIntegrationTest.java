package com.iedev.flowmanager.application.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.iedev.flowmanager.adapter.out.persistence.adapter.ConversionTaskPersistenceAdapter;
import com.iedev.flowmanager.adapter.out.persistence.adapter.InboxEventPersistenceAdapter;
import com.iedev.flowmanager.adapter.out.persistence.adapter.StorageCleanupPersistenceAdapter;
import com.iedev.flowmanager.application.event.ConversionResultEvent;
import com.iedev.flowmanager.application.port.out.StorageCleanupRepositoryPort;
import com.iedev.flowmanager.config.ConversionProperties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

@Testcontainers
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({
        ProcessConversionResultService.class,
        ConversionTaskPersistenceAdapter.class,
        InboxEventPersistenceAdapter.class,
        StorageCleanupPersistenceAdapter.class,
        ProcessConversionResultServiceIntegrationTest.TestConfig.class
})
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class ProcessConversionResultServiceIntegrationTest {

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
    private ProcessConversionResultService service;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    @Qualifier("storageCleanupRepositoryPort")
    private StorageCleanupRepositoryPort storageCleanupRepository;

    @Autowired
    private StorageCleanupPersistenceAdapter realStorageCleanupPersistenceAdapter;

    @BeforeEach
    void cleanDatabase() {
        jdbcTemplate.execute("DELETE FROM inbox_events");
        jdbcTemplate.execute("DELETE FROM conversion_tasks");
        clearInvocations(storageCleanupRepository);
        jdbcTemplate.execute("DELETE FROM storage_cleanup_items");
    }

    @Test
    void process_shouldSaveInboxEventAndCompleteConversionTask() {
        UUID taskId = UUID.randomUUID();
        UUID requestEventId = UUID.randomUUID();
        UUID resultEventId = UUID.randomUUID();

        Instant requestPublishedAt = Instant.now()
                .truncatedTo(ChronoUnit.MICROS)
                .minusSeconds(30);

        Instant completedAt = requestPublishedAt.plusSeconds(10);

        insertProcessingTask(taskId, requestEventId, requestPublishedAt);

        var resultObject = new ConversionResultEvent.ResultObject(
                "result-bucket",
                "converted/result.pdf",
                "result.pdf"
        );

        var event = new ConversionResultEvent(
                resultEventId,
                requestEventId,
                "COMPLETED",
                resultObject,
                List.of(),
                null,
                completedAt
        );

        String payload = """
                {
                    "eventId": "%s",
                    "correlationId": "%s",
                    "status": "COMPLETED"
                }
                """.formatted(resultEventId, requestEventId);

        service.process(event, payload);

        Integer inboxCount = jdbcTemplate.queryForObject(
                """
                SELECT COUNT(*)
                FROM inbox_events
                WHERE event_id = ?
                """,
                Integer.class,
                resultEventId
        );

        assertEquals(1, inboxCount);

        String processingStatus = jdbcTemplate.queryForObject(
                """
                SELECT processing_status
                FROM inbox_events
                WHERE event_id = ?
                """,
                String.class,
                resultEventId
        );

        assertEquals("PROCESSED", processingStatus);

        var task = jdbcTemplate.queryForMap(
                """
                SELECT status,
                       result_bucket,
                       result_object_key,
                       result_file_name,
                       completed_at,
                       expires_at,
                       error_code,
                       error_message
                FROM conversion_tasks
                WHERE id = ?
                """,
                taskId
        );

        assertEquals("COMPLETED", task.get("status"));
        assertEquals("result-bucket", task.get("result_bucket"));
        assertEquals("converted/result.pdf", task.get("result_object_key"));
        assertEquals("result.pdf", task.get("result_file_name"));

        assertEquals(
                completedAt,
                ((Timestamp) task.get("completed_at")).toInstant()
        );

        assertEquals(
                completedAt.plus(Duration.ofDays(7)),
                ((Timestamp) task.get("expires_at")).toInstant()
        );

        assertNull(task.get("error_code"));
        assertNull(task.get("error_message"));
    }

    private void insertProcessingTask(
            UUID taskId,
            UUID requestEventId,
            Instant requestPublishedAt
    ) {
        jdbcTemplate.update(
                """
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
                VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                """,
                taskId,
                "PROCESSING",
                "source-bucket",
                "uploads/source.txt",
                "source.txt",
                requestEventId,
                Timestamp.from(requestPublishedAt),
                Timestamp.from(requestPublishedAt.minusSeconds(60))
        );
    }

    @Test
    void process_shouldFailTaskWhenConversionResultIsFailed() {
        UUID taskId = UUID.randomUUID();
        UUID requestEventId = UUID.randomUUID();
        UUID resultEventId = UUID.randomUUID();

        Instant requestPublishedAt = Instant.now()
                .minus(Duration.ofMinutes(5))
                .truncatedTo(ChronoUnit.MICROS);

        Instant completedAt = Instant.now()
                .truncatedTo(ChronoUnit.MICROS);

        insertProcessingTask(taskId, requestEventId, requestPublishedAt);

        var event = new ConversionResultEvent(
                resultEventId,
                requestEventId,
                "FAILED",
                null,
                List.of(),
                new ConversionResultEvent.ErrorDetails(
                        "CONVERSION_FAILED",
                        "Conversion failed"
                ),
                completedAt
        );

        String payload = """
            {
                "eventId": "%s",
                "correlationId": "%s",
                "status": "FAILED"
            }
            """.formatted(resultEventId, requestEventId);

        service.process(event, payload);

        var task = jdbcTemplate.queryForMap(
                """
                SELECT status,
                       completed_at,
                       error_code,
                       error_message
                FROM conversion_tasks
                WHERE id = ?
                """,
                taskId
        );

        assertEquals("FAILED", task.get("status"));
        assertEquals("CONVERSION_FAILED", task.get("error_code"));
        assertEquals("Conversion failed", task.get("error_message"));
        assertEquals(
                completedAt,
                ((Timestamp) task.get("completed_at")).toInstant()
        );

        Integer inboxCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM inbox_events WHERE event_id = ?",
                Integer.class,
                resultEventId
        );

        assertEquals(1, inboxCount);

        String processingStatus = jdbcTemplate.queryForObject(
                """
                SELECT processing_status
                FROM inbox_events
                WHERE event_id = ?
                """,
                String.class,
                resultEventId
        );

        assertEquals("PROCESSED", processingStatus);

        verifyNoInteractions(storageCleanupRepository);
    }

    @Test
    void process_shouldSaveInboxEventWhenTaskDoesNotExist() {
        UUID requestEventId = UUID.randomUUID();
        UUID resultEventId = UUID.randomUUID();

        Instant completedAt = Instant.now()
                .truncatedTo(ChronoUnit.MICROS);

        var event = new ConversionResultEvent(
                resultEventId,
                requestEventId,
                "FAILED",
                null,
                List.of(),
                new ConversionResultEvent.ErrorDetails(
                        "CONVERSION_FAILED",
                        "Conversion failed"
                ),
                completedAt
        );

        String payload = """
            {
                "eventId": "%s",
                "correlationId": "%s",
                "status": "FAILED"
            }
            """.formatted(resultEventId, requestEventId);

        service.process(event, payload);

        Integer inboxCount = jdbcTemplate.queryForObject(
                """
                SELECT COUNT(*)
                FROM inbox_events
                WHERE event_id = ?
                """,
                Integer.class,
                resultEventId
        );

        assertEquals(1, inboxCount);

        String processingStatus = jdbcTemplate.queryForObject(
                """
                SELECT processing_status
                FROM inbox_events
                WHERE event_id = ?
                """,
                String.class,
                resultEventId
        );

        assertEquals("UNKNOWN_TASK", processingStatus);

        Integer taskCount = jdbcTemplate.queryForObject(
                """
                SELECT COUNT(*)
                FROM conversion_tasks
                WHERE request_event_id = ?
                """,
                Integer.class,
                requestEventId
        );

        assertEquals(0, taskCount);

        verifyNoInteractions(storageCleanupRepository);
    }

    @Test
    void process_shouldIgnoreDuplicateResultEvent() {
        UUID taskId = UUID.randomUUID();
        UUID requestEventId = UUID.randomUUID();
        UUID resultEventId = UUID.randomUUID();

        Instant requestPublishedAt = Instant.now()
                .minus(Duration.ofMinutes(5))
                .truncatedTo(ChronoUnit.MICROS);

        Instant completedAt = Instant.now()
                .truncatedTo(ChronoUnit.MICROS);

        insertProcessingTask(taskId, requestEventId, requestPublishedAt);

        var event = new ConversionResultEvent(
                resultEventId,
                requestEventId,
                "FAILED",
                null,
                List.of(),
                new ConversionResultEvent.ErrorDetails(
                        "CONVERSION_FAILED",
                        "Conversion failed"
                ),
                completedAt
        );

        String payload = """
            {
                "eventId": "%s",
                "correlationId": "%s",
                "status": "FAILED"
            }
            """.formatted(resultEventId, requestEventId);

        service.process(event, payload);
        service.process(event, payload);

        Integer inboxCount = jdbcTemplate.queryForObject(
                """
                SELECT COUNT(*)
                FROM inbox_events
                WHERE event_id = ?
                """,
                Integer.class,
                resultEventId
        );

        assertEquals(1, inboxCount);

        String processingStatus = jdbcTemplate.queryForObject(
                """
                SELECT processing_status
                FROM inbox_events
                WHERE event_id = ?
                """,
                String.class,
                resultEventId
        );

        assertEquals("PROCESSED", processingStatus);

        Map<String, Object> task = jdbcTemplate.queryForMap(
                """
                SELECT status, error_code, error_message
                FROM conversion_tasks
                WHERE id = ?
                """,
                taskId
        );

        assertEquals("FAILED", task.get("status"));
        assertEquals("CONVERSION_FAILED", task.get("error_code"));
        assertEquals("Conversion failed", task.get("error_message"));
    }

    @Test
    void process_shouldSaveLateResultWhenTaskIsAlreadyCompleted() {
        UUID taskId = UUID.randomUUID();
        UUID requestEventId = UUID.randomUUID();
        UUID firstResultEventId = UUID.randomUUID();
        UUID lateResultEventId = UUID.randomUUID();

        Instant requestPublishedAt = Instant.now()
                .minus(Duration.ofMinutes(5))
                .truncatedTo(ChronoUnit.MICROS);

        Instant firstCompletedAt = Instant.now()
                .minus(Duration.ofMinutes(2))
                .truncatedTo(ChronoUnit.MICROS);

        Instant lateCompletedAt = Instant.now()
                .truncatedTo(ChronoUnit.MICROS);

        insertProcessingTask(taskId, requestEventId, requestPublishedAt);

        var firstEvent = new ConversionResultEvent(
                firstResultEventId,
                requestEventId,
                "COMPLETED",
                new ConversionResultEvent.ResultObject(
                        "result-bucket",
                        "converted/first.pdf",
                        "first.pdf"
                ),
                List.of(),
                null,
                firstCompletedAt
        );

        String firstPayload = """
            {
                "eventId": "%s",
                "correlationId": "%s",
                "status": "COMPLETED"
            }
            """.formatted(firstResultEventId, requestEventId);

        var lateEvent = new ConversionResultEvent(
                lateResultEventId,
                requestEventId,
                "COMPLETED",
                new ConversionResultEvent.ResultObject(
                        "late-bucket",
                        "converted/late.pdf",
                        "late.pdf"
                ),
                List.of(),
                null,
                lateCompletedAt
        );

        String latePayload = """
            {
                "eventId": "%s",
                "correlationId": "%s",
                "status": "COMPLETED"
            }
            """.formatted(lateResultEventId, requestEventId);

        service.process(firstEvent, firstPayload);
        service.process(lateEvent, latePayload);

        String taskStatus = jdbcTemplate.queryForObject(
                """
                SELECT status
                FROM conversion_tasks
                WHERE id = ?
                """,
                String.class,
                taskId
        );

        assertEquals("COMPLETED", taskStatus);

        Timestamp actualCompletedAt = jdbcTemplate.queryForObject(
                """
                SELECT completed_at
                FROM conversion_tasks
                WHERE id = ?
                """,
                Timestamp.class,
                taskId
        );

        assertEquals(firstCompletedAt, actualCompletedAt.toInstant());

        Integer cleanupCount = jdbcTemplate.queryForObject(
                """
                SELECT COUNT(*)
                FROM storage_cleanup_items
                WHERE bucket = ?
                  AND object_key = ?
                """,
                Integer.class,
                "result-bucket",
                "converted/result.pdf"
        );

        assertEquals(0, cleanupCount);

        Integer inboxCount = jdbcTemplate.queryForObject(
                """
                SELECT COUNT(*)
                FROM inbox_events
                WHERE event_id IN (?, ?)
                """,
                Integer.class,
                firstResultEventId,
                lateResultEventId
        );

        assertEquals(2, inboxCount);

        String lateProcessingStatus = jdbcTemplate.queryForObject(
                """
                SELECT processing_status
                FROM inbox_events
                WHERE event_id = ?
                """,
                String.class,
                lateResultEventId
        );

        assertEquals("LATE_RESULT", lateProcessingStatus);

        verify(storageCleanupRepository).enqueue(
                eq("late-bucket"),
                eq("converted/late.pdf"),
                any(Instant.class)
        );
    }


    @Test
    void process_shouldRollbackTransactionWhenCleanupEnqueueFails() {
        UUID taskId = UUID.randomUUID();
        UUID requestEventId = UUID.randomUUID();
        UUID resultEventId = UUID.randomUUID();

        Instant requestPublishedAt = Instant.now()
                .minus(Duration.ofMinutes(5))
                .truncatedTo(ChronoUnit.MICROS);

        Instant completedAt = requestPublishedAt.plus(Duration.ofMinutes(61));

        insertProcessingTask(taskId, requestEventId, requestPublishedAt);

        var event = new ConversionResultEvent(
                resultEventId,
                requestEventId,
                "COMPLETED",
                new ConversionResultEvent.ResultObject(
                        "result-bucket",
                        "converted/result.pdf",
                        "result.pdf"
                ),
                List.of(),
                null,
                completedAt
        );

        String payload = """
            {
                "eventId": "%s",
                "correlationId": "%s",
                "status": "COMPLETED"
            }
            """.formatted(resultEventId, requestEventId);

        doAnswer(invocation -> {
            String bucket = invocation.getArgument(0);
            String objectKey = invocation.getArgument(1);
            Instant createdAt = invocation.getArgument(2);

            boolean inserted = realStorageCleanupPersistenceAdapter.enqueue(
                    bucket,
                    objectKey,
                    createdAt
            );

            assertEquals(true, inserted);

            throw new RuntimeException("Cleanup enqueue failed");
        }).when(storageCleanupRepository).enqueue(
                eq("result-bucket"),
                eq("converted/result.pdf"),
                any(Instant.class)
        );

        assertThrows(RuntimeException.class, () -> service.process(event, payload));

        Integer inboxCount = jdbcTemplate.queryForObject(
                """
                SELECT COUNT(*)
                FROM inbox_events
                WHERE event_id = ?
                """,
                Integer.class,
                resultEventId
        );

        assertEquals(0, inboxCount);

        String taskStatus = jdbcTemplate.queryForObject(
                """
                SELECT status
                FROM conversion_tasks
                WHERE id = ?
                """,
                String.class,
                taskId
        );

        assertEquals("PROCESSING", taskStatus);
    }









    @TestConfiguration
    static class TestConfig {

        @Bean
        ConversionProperties conversionProperties() {
            return new ConversionProperties(
                    Duration.ofDays(7),
                    Duration.ofMinutes(60),
                    Duration.ofMinutes(1),
                    50,
                    Duration.ofMinutes(5),
                    50,
                    "to-convert",
                    "converted",
                    "converted-dlt"
            );
        }

        @Bean
        @Primary
        ObjectMapper objectMapper() {
            return new ObjectMapper();
        }

        @Bean
        @Primary
        StorageCleanupRepositoryPort storageCleanupRepositoryPort() {
            return mock(StorageCleanupRepositoryPort.class);
        }
    }
}