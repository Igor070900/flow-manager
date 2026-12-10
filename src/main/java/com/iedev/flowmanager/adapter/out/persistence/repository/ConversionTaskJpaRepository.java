package com.iedev.flowmanager.adapter.out.persistence.repository;

import com.iedev.flowmanager.adapter.out.persistence.entity.ConversionTaskEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface ConversionTaskJpaRepository extends JpaRepository<ConversionTaskEntity, UUID> {
}
