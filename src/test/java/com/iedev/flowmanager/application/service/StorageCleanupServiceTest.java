package com.iedev.flowmanager.application.service;

import com.iedev.flowmanager.application.model.ReservedStorageCleanupItem;
import com.iedev.flowmanager.application.port.out.ObjectStoragePort;
import com.iedev.flowmanager.application.port.out.StorageCleanupRepositoryPort;
import com.iedev.flowmanager.config.CleanupProperties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class StorageCleanupServiceTest {

    private static final int BATCH_SIZE = 10;
    private static final Duration RESERVATION_DURATION = Duration.ofMinutes(5);
    private static final Duration INITIAL_RETRY_DELAY = Duration.ofSeconds(10);
    private static final Duration MAX_RETRY_DELAY = Duration.ofMinutes(5);

    @Mock
    private StorageCleanupRepositoryPort cleanupRepository;

    @Mock
    private ObjectStoragePort objectStorage;

    private StorageCleanupService service;

    @BeforeEach
    void setUp() {
        CleanupProperties properties = new CleanupProperties(
                BATCH_SIZE,
                Duration.ofSeconds(1),
                RESERVATION_DURATION,
                INITIAL_RETRY_DELAY,
                MAX_RETRY_DELAY,
                0.0
        );

        CleanupRetryPolicy retryPolicy = new CleanupRetryPolicy(properties);

        service = new StorageCleanupService(
                cleanupRepository,
                objectStorage,
                retryPolicy,
                properties
        );
    }

    @Test
    void shouldDoNothingWhenThereAreNoPendingItems() {
        when(cleanupRepository.reservePending(
                any(Instant.class),
                any(Instant.class),
                eq(BATCH_SIZE)
        )).thenReturn(List.of());

        service.processPendingItems();

        verify(cleanupRepository).reservePending(
                any(Instant.class),
                any(Instant.class),
                eq(BATCH_SIZE)
        );

        verifyNoInteractions(objectStorage);
    }

    @Test
    void shouldDeleteObjectAndMarkItemAsDeleted() {
        ReservedStorageCleanupItem item = createItem(0);

        when(cleanupRepository.reservePending(
                any(Instant.class),
                any(Instant.class),
                eq(BATCH_SIZE)
        )).thenReturn(List.of(item));

        when(cleanupRepository.markDeleted(
                eq(item.id()),
                eq(item.lockToken()),
                any(Instant.class)
        )).thenReturn(true);

        service.processPendingItems();

        verify(objectStorage).delete(item.bucket(), item.objectKey());

        verify(cleanupRepository).markDeleted(
                eq(item.id()),
                eq(item.lockToken()),
                any(Instant.class)
        );

        verify(cleanupRepository, never()).markFailed(
                any(UUID.class),
                any(UUID.class),
                any(Instant.class),
                any(String.class)
        );
    }

    @Test
    void shouldMarkItemAsFailedWhenObjectDeletionFails() {
        ReservedStorageCleanupItem item = createItem(2);

        when(cleanupRepository.reservePending(
                any(Instant.class),
                any(Instant.class),
                eq(BATCH_SIZE)
        )).thenReturn(List.of(item));

        doThrow(new IllegalStateException("Storage unavailable"))
                .when(objectStorage)
                .delete(item.bucket(), item.objectKey());

        when(cleanupRepository.markFailed(
                eq(item.id()),
                eq(item.lockToken()),
                any(Instant.class),
                eq("Storage unavailable")
        )).thenReturn(true);

        Instant before = Instant.now();

        service.processPendingItems();

        Instant after = Instant.now();

        ArgumentCaptor<Instant> nextAttemptCaptor =
                ArgumentCaptor.forClass(Instant.class);

        verify(cleanupRepository).markFailed(
                eq(item.id()),
                eq(item.lockToken()),
                nextAttemptCaptor.capture(),
                eq("Storage unavailable")
        );

        Instant nextAttemptAt = nextAttemptCaptor.getValue();

        // attempts = 2, следующая попытка = 3,
        // задержка = 10 * 2^(3 - 1) = 40 секунд.
        assertTrue(
                !nextAttemptAt.isBefore(before.plusSeconds(40))
                && !nextAttemptAt.isAfter(after.plusSeconds(40))
        );

        verify(cleanupRepository, never()).markDeleted(
                any(UUID.class),
                any(UUID.class),
                any(Instant.class)
        );
    }

    @Test
    void shouldUseExceptionClassNameWhenErrorMessageIsNull() {
        ReservedStorageCleanupItem item = createItem(0);

        when(cleanupRepository.reservePending(
                any(Instant.class),
                any(Instant.class),
                eq(BATCH_SIZE)
        )).thenReturn(List.of(item));

        doThrow(new RuntimeException())
                .when(objectStorage)
                .delete(item.bucket(), item.objectKey());

        when(cleanupRepository.markFailed(
                eq(item.id()),
                eq(item.lockToken()),
                any(Instant.class),
                eq("RuntimeException")
        )).thenReturn(true);

        service.processPendingItems();

        verify(cleanupRepository).markFailed(
                eq(item.id()),
                eq(item.lockToken()),
                any(Instant.class),
                eq("RuntimeException")
        );
    }

    @Test
    void shouldContinueProcessingWhenReservationIsNoLongerValid() {
        ReservedStorageCleanupItem item = createItem(0);

        when(cleanupRepository.reservePending(
                any(Instant.class),
                any(Instant.class),
                eq(BATCH_SIZE)
        )).thenReturn(List.of(item));

        when(cleanupRepository.markDeleted(
                eq(item.id()),
                eq(item.lockToken()),
                any(Instant.class)
        )).thenReturn(false);

        service.processPendingItems();

        verify(objectStorage).delete(item.bucket(), item.objectKey());
        verify(cleanupRepository).markDeleted(
                eq(item.id()),
                eq(item.lockToken()),
                any(Instant.class)
        );
    }

    @Test
    void shouldContinueProcessingNextItemWhenUnexpectedErrorOccurs() {
        ReservedStorageCleanupItem firstItem = createItem(0);
        ReservedStorageCleanupItem secondItem = createItem(0);

        when(cleanupRepository.reservePending(
                any(Instant.class),
                any(Instant.class),
                eq(BATCH_SIZE)
        )).thenReturn(List.of(firstItem, secondItem));

        doThrow(new IllegalStateException("Database update failed"))
                .when(cleanupRepository)
                .markDeleted(
                        eq(firstItem.id()),
                        eq(firstItem.lockToken()),
                        any(Instant.class)
                );

        when(cleanupRepository.markDeleted(
                eq(secondItem.id()),
                eq(secondItem.lockToken()),
                any(Instant.class)
        )).thenReturn(true);

        service.processPendingItems();

        verify(objectStorage).delete(
                firstItem.bucket(),
                firstItem.objectKey()
        );

        verify(objectStorage).delete(
                secondItem.bucket(),
                secondItem.objectKey()
        );

        verify(cleanupRepository).markDeleted(
                eq(secondItem.id()),
                eq(secondItem.lockToken()),
                any(Instant.class)
        );
    }

    private ReservedStorageCleanupItem createItem(int attempts) {
        UUID id = UUID.randomUUID();

        return new ReservedStorageCleanupItem(
                id,
                "uploads",
                "source/" + id + ".pdf",
                UUID.randomUUID(),
                attempts
        );
    }
}