package com.iedev.flowmanager.adapter.out.persistence.repository;

import com.iedev.flowmanager.adapter.out.persistence.entity.ConversionTaskEntity;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;

import java.util.Optional;
import java.util.UUID;

public interface ConversionTaskJpaRepository extends JpaRepository<ConversionTaskEntity, UUID> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<ConversionTaskEntity> findByRequestEventId(UUID requestEventId);
}
