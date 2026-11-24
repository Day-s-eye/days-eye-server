package com.dayseye.server.production.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDateTime;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * metadata_versions: DAISY 구조(목차·쪽 표시·서지)의 버전. 덮어쓰지 않고 쌓는다.
 * 본문은 S3 projects/{projectId}/metadata/v{version}.json (MetadataDocument 모양). RULE은 워커가 DB에 직접 넣는다.
 */
@Entity
@Table(name = "metadata_versions")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class MetadataVersion {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "project_id", nullable = false, updatable = false)
    private Long projectId;

    @Column(nullable = false, updatable = false)
    private int version;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(nullable = false, length = 30, updatable = false)
    private MetadataSource source;

    @Column(name = "base_version", updatable = false)
    private Integer baseVersion;

    @Column(name = "s3_key", nullable = false, length = 512, updatable = false)
    private String s3Key;

    @Column(name = "job_id", updatable = false)
    private Long jobId;

    @Column(name = "created_by", updatable = false)
    private Long createdBy;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    /** 검수자가 고친 버전 (수정 API) */
    public static MetadataVersion human(long projectId, int version, int baseVersion, String s3Key, long userId,
                                        LocalDateTime nowUtc) {
        MetadataVersion metadata = new MetadataVersion();
        metadata.projectId = projectId;
        metadata.version = version;
        metadata.source = MetadataSource.HUMAN;
        metadata.baseVersion = baseVersion;
        metadata.s3Key = s3Key;
        metadata.createdBy = userId;
        metadata.createdAt = nowUtc;
        return metadata;
    }
}
