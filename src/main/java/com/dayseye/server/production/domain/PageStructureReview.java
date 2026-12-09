package com.dayseye.server.production.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDateTime;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * page_structure_reviews: 구조 검수에서 사람이 "이 쪽 구조를 확인했다"고 표시한 기록 (2026-12-09).
 * 쪽마다 한 줄. 확인을 풀면 행을 지운다. 구조를 저장할 때 블록이 실제로 바뀐 쪽의 행도 지운다.
 */
@Entity
@Table(name = "page_structure_reviews")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class PageStructureReview {

    @Id
    @Column(name = "page_id")
    private Long pageId;

    /** 확인할 때 본 구조(메타데이터) 버전 */
    @Column(name = "metadata_version", nullable = false)
    private int metadataVersion;

    @Column(name = "checked_by", nullable = false)
    private Long checkedBy;

    @Column(name = "checked_at", nullable = false)
    private LocalDateTime checkedAt;

    public static PageStructureReview of(long pageId, int metadataVersion, long checkedBy, LocalDateTime nowUtc) {
        PageStructureReview review = new PageStructureReview();
        review.pageId = pageId;
        review.metadataVersion = metadataVersion;
        review.checkedBy = checkedBy;
        review.checkedAt = nowUtc;
        return review;
    }

    /** 다시 확인: 확인한 사람·시각·버전을 바꾼다 */
    public void recheck(int metadataVersion, long checkedBy, LocalDateTime nowUtc) {
        this.metadataVersion = metadataVersion;
        this.checkedBy = checkedBy;
        this.checkedAt = nowUtc;
    }
}
