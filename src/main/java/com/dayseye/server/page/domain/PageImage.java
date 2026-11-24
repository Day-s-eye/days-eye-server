package com.dayseye.server.page.domain;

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
 * page_images: 한 쪽을 찍은 사진. 재촬영하면 버전(1, 2, …)이 늘고 이전 사진은 이력으로 남는다 (바꾸지 않음).
 * S3 키: projects/{projectId}/pages/{pageId}/img/v{version}/original.{jpg|png}, thumb.jpg
 */
@Entity
@Table(name = "page_images")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class PageImage {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "page_id", nullable = false, updatable = false)
    private Long pageId;

    @Column(nullable = false, updatable = false)
    private int version;

    @Column(name = "image_key", nullable = false, length = 512, updatable = false)
    private String imageKey;

    @Column(name = "thumb_key", nullable = false, length = 512, updatable = false)
    private String thumbKey;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "capture_mode", nullable = false, length = 30, updatable = false)
    private CaptureMode captureMode;

    @Column(name = "uploaded_by", nullable = false, updatable = false)
    private Long uploadedBy;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    public static PageImage of(long pageId, int version, String imageKey, String thumbKey, CaptureMode captureMode,
                               long uploadedBy, LocalDateTime nowUtc) {
        PageImage image = new PageImage();
        image.pageId = pageId;
        image.version = version;
        image.imageKey = imageKey;
        image.thumbKey = thumbKey;
        image.captureMode = captureMode;
        image.uploadedBy = uploadedBy;
        image.createdAt = nowUtc;
        return image;
    }
}
