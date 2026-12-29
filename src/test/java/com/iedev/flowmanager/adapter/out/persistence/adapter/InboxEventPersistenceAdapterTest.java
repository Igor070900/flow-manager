package com.iedev.flowmanager.adapter.out.persistence.adapter;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.iedev.flowmanager.domain.model.InboxEvent;
import com.iedev.flowmanager.domain.model.InboxProcessingStatus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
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

import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@Testcontainers
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({
        InboxEventPersistenceAdapter.class,
        InboxEventPersistenceAdapterTest.TestConfig.class
})
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class InboxEventPersistenceAdapterTest {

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
    private InboxEventPersistenceAdapter adapter;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @BeforeEach
    void cleanDatabase() {
        jdbcTemplate.execute("DELETE FROM inbox_events");
    }

    @Test
    void saveIfAbsent_shouldInsertEventWhenItDoesNotExist() {
        UUID eventId = UUID.randomUUID();
        UUID correlationId = UUID.randomUUID();
        Instant receivedAt = Instant.now();

        InboxEvent event = new InboxEvent(
                eventId,
                correlationId,
                """
                {"status":"COMPLETED"}
                """,
                InboxProcessingStatus.PROCESSED,
                receivedAt
        );

        boolean inserted = saveIfAbsentInTransaction(event);

        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM inbox_events WHERE event_id = ?",
                Integer.class,
                eventId
        );

        assertThat(inserted).isTrue();
        assertThat(count).isEqualTo(1);
    }

    @Test
    void saveIfAbsent_shouldIgnoreDuplicateEventId() {
        UUID eventId = UUID.randomUUID();
        UUID correlationId = UUID.randomUUID();
        Instant receivedAt = Instant.now();

        InboxEvent event = new InboxEvent(
                eventId,
                correlationId,
                """
                {"status":"COMPLETED"}
                """,
                InboxProcessingStatus.PROCESSED,
                receivedAt
        );

        boolean firstInsert = saveIfAbsentInTransaction(event);
        boolean secondInsert = saveIfAbsentInTransaction(event);

        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM inbox_events WHERE event_id = ?",
                Integer.class,
                eventId
        );

        assertThat(firstInsert).isTrue();
        assertThat(secondInsert).isFalse();
        assertThat(count).isEqualTo(1);
    }

    @TestConfiguration
    static class TestConfig {

        @Bean
        @Primary
        ObjectMapper objectMapper() {
            return new ObjectMapper();
        }
    }

    private boolean saveIfAbsentInTransaction(InboxEvent event) {
        TransactionTemplate transactionTemplate =
                new TransactionTemplate(transactionManager);

        return transactionTemplate.execute(status ->
                adapter.saveIfAbsent(event)
        );
    }
}