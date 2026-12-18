package com.iedev.flowmanager.adapter.out.persistence.repository;

import com.iedev.flowmanager.adapter.out.persistence.entity.ConversionTaskEntity;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;
import java.util.UUID;

public interface ConversionTaskJpaRepository extends JpaRepository<ConversionTaskEntity, UUID> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<ConversionTaskEntity> findByRequestEventId(UUID requestEventId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT t FROM ConversionTaskEntity t WHERE t.id = :id") // для верной интерпритации Hibernate
    Optional<ConversionTaskEntity> findByIdForUpdate(@Param("id") UUID id);
}
