package com.iedev.flowmanager.adapter.out.persistence.repository;

import com.iedev.flowmanager.adapter.out.persistence.entity.ConversionTaskEntity;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * JPA-репозиторий для хранения и поиска задач конвертации.
 *
 * <p>Предоставляет стандартные операции Spring Data JPA,
 * а также запросы с блокировкой строк для конкурентной обработки задач.</p>
 */
public interface ConversionTaskJpaRepository extends JpaRepository<ConversionTaskEntity, UUID> {

    /**
     * Находит задачу конвертации по идентификатору Kafka-события
     * с блокировкой строки для обновления.
     *
     * @param requestEventId идентификатор события запроса на конвертацию
     * @return найденная задача или пустой Optional, если задача отсутствует
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<ConversionTaskEntity> findByRequestEventId(UUID requestEventId);

    /**
     * Находит задачу конвертации по её идентификатору
     * с блокировкой строки для обновления.
     *
     * @param id идентификатор задачи конвертации
     * @return найденная задача или пустой Optional, если задача отсутствует
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT t FROM ConversionTaskEntity t WHERE t.id = :id")
    Optional<ConversionTaskEntity> findByIdForUpdate(@Param("id") UUID id);

    /**
     * Находит задачи конвертации, для которых истёк срок ожидания результата.
     *
     * <p>Выбираются только задачи в состоянии PROCESSING,
     * у которых запрос был опубликован не позднее указанного deadline.
     * Блокировка строк и SKIP LOCKED позволяют нескольким экземплярам
     * приложения обрабатывать разные задачи параллельно.</p>
     *
     * @param deadline крайний срок ожидания результата конвертации
     * @param limit максимальное количество задач
     * @return список задач с истёкшим сроком ожидания
     */
    @Query(value = """
        SELECT *
        FROM conversion_tasks
        WHERE status = 'PROCESSING'
          AND request_published_at IS NOT NULL
          AND request_published_at <= :deadline
        ORDER BY request_published_at
        LIMIT :limit
        FOR UPDATE SKIP LOCKED
        """, nativeQuery = true)
    List<ConversionTaskEntity> findExpiredProcessingTasks(
            @Param("deadline") Instant deadline,
            @Param("limit") int limit
    );

    /**
     * Находит завершённые задачи конвертации с истёкшим сроком хранения.
     *
     * <p>Выбираются задачи в состояниях COMPLETED и FAILED,
     * срок хранения которых истёк. Блокировка строк и SKIP LOCKED
     * позволяют нескольким экземплярам приложения обрабатывать
     * разные задачи параллельно.</p>
     *
     * @param now текущее время
     * @param limit максимальное количество задач
     * @return список завершённых задач с истёкшим сроком хранения
     */
    @Query(value = """
        SELECT *
        FROM conversion_tasks
        WHERE status IN ('COMPLETED', 'FAILED')
          AND expires_at IS NOT NULL
          AND expires_at <= :now
        ORDER BY expires_at
        LIMIT :limit
        FOR UPDATE SKIP LOCKED
        """, nativeQuery = true)
    List<ConversionTaskEntity> findExpiredCompletedTasks(
            @Param("now") Instant now,
            @Param("limit") int limit
    );
}