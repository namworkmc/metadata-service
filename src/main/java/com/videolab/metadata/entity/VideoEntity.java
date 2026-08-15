package com.videolab.metadata.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
@Entity
@Table(name = "videos")
public class VideoEntity {

    public enum VideoStatus {
        UNKNOWN,
        UPLOADED,
        PROCESSING,
        PROCESSED,
        FAILED
    }

    @Id
    private String videoId;

    private String title;

    @Enumerated(EnumType.STRING)
    private VideoStatus status;

    private String bucket;

    @Column(name = "original_key")
    private String originalKey;

    @Column(name = "processed_key")
    private String processedKey;

    @Column(name = "content_type")
    private String contentType;

    @Column(name = "size_bytes")
    private long sizeBytes;

    @Column(name = "duration_seconds")
    private long durationSeconds;

    @Column(name = "failure_reason")
    private String failureReason;

    @Column(name = "created_at_epoch_ms")
    private long createdAtEpochMs;

    @Column(name = "updated_at_epoch_ms")
    private long updatedAtEpochMs;
}
