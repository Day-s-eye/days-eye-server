package com.dayseye.server.page.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * page_texts: 사진에서 나온 텍스트의 버전. 덮어쓰지 않고 쌓는다 (OCR → PROOF → HUMAN …).
 * - 버전은 페이지 안에서 1부터 (재촬영해도 이어짐). 어느 사진에서 나온 것인지는 image_id
 * - 본문(md)은 S3: projects/{projectId}/pages/{pageId}/texts/v{version}.md
 * - OCR·PROOF는 워커가 DB에 직접 넣고, 서버는 HUMAN만 만든다
 */
@Entity
@Table(name = "page_texts")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class PageText {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "page_id", nullable = false, updatable = false)
    private Long pageId;

    @Column(nullable = false, updatable = false)
    private int version;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(nullable = false, length = 30, updatable = false)
    private TextKind kind;

    @Column(name = "image_id", nullable = false, updatable = false)
    private Long imageId;

    @Column(name = "base_version", updatable = false)
    private Integer baseVersion;

    @Column(name = "md_key", nullable = false, length = 512, updatable = false)
    private String mdKey;

    @Column(name = "meta_key", length = 512, updatable = false)
    private String metaKey;

    @Column(precision = 5, scale = 4, updatable = false)
    private BigDecimal confidence;

    @Column(name = "job_id", updatable = false)
    private Long jobId;

    @Column(name = "created_by", updatable = false)
    private Long createdBy;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    /** 사람이 고친 버전 (정정 API) */
    public static PageText human(long pageId, int version, long imageId, int baseVersion, String mdKey, long userId,
                                 LocalDateTime nowUtc) {
        PageText text = new PageText();
        text.pageId = pageId;
        text.version = version;
        text.kind = TextKind.HUMAN;
        text.imageId = imageId;
        text.baseVersion = baseVersion;
        text.mdKey = mdKey;
        text.createdBy = userId;
        text.createdAt = nowUtc;
        return text;
    }
}
