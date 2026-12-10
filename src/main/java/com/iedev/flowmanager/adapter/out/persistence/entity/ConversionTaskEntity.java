package com.iedev.flowmanager.adapter.out.persistence.entity;

import com.iedev.flowmanager.domain.model.ConversionStatus;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(name = "conversion_tasks")
public class ConversionTaskEntity {

    @Id
    private UUID id;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private ConversionStatus status;

    @Column(name = "source_bucket", nullable = false, length = 255)
    private String sourceBucket;

    @Column(name = "source_object_key", nullable = false, length = 1024)
    private String sourceObjectKey;

    @Column(name = "source_file_name", nullable = false, length = 255)
    private String sourceFileName;

    @Column(name = "request_event_id", nullable = false, unique = true)
    private UUID requestEventId;

    @Column(name = "request_published_at")
    private Instant requestPublishedAt;

    @Column(name = "result_bucket", length = 255)
    private String resultBucket;

    @Column(name = "result_object_key", length = 1024)
    private String resultObjectKey;

    @Column(name = "result_file_name", length = 255)
    private String resultFileName;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "completed_at")
    private Instant completedAt;

    @Column(name = "expires_at")
    private Instant expiresAt;

    @Column(name = "error_code", length = 100)
    private String errorCode;

    @Column(name = "error_message")
    private String errorMessage;
}