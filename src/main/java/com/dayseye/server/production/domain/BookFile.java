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
 * book_files: 완성 도서 파일(HWP·HWPX). 변환할 때마다 버전이 늘어난다. 워커가 DB에 직접 넣고 서버는 읽기만 한다.
 * S3 키는 워커가 정한다 (projects/{projectId}/books/v{version}.hwpx, HWP면 .hwp).
 */
@Entity
@Table(name = "book_files")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class BookFile {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "project_id", nullable = false, updatable = false)
    private Long projectId;

    @Column(nullable = false, updatable = false)
    private int version;

    @Column(name = "metadata_version_id", nullable = false, updatable = false)
    private Long metadataVersionId;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(nullable = false, length = 30, updatable = false)
    private FileFormat format;

    @Column(name = "s3_key", nullable = false, length = 512, updatable = false)
    private String s3Key;

    @Column(name = "job_id", updatable = false)
    private Long jobId;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;
}
