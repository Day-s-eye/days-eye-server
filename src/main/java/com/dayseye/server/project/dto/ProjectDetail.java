package com.dayseye.server.project.dto;

import com.dayseye.server.project.domain.ProjectStatus;
import com.dayseye.server.user.dto.UserRef;
import java.time.OffsetDateTime;

/**
 * 프로젝트 상세 (생성·수정 응답도 같은 모양). 목록 항목의 필드 + 아래 필드.
 *
 * @param currentJob            가장 최근 책 단위 작업이 PENDING·RUNNING·FAILED면 그 작업, 아니면 null
 * @param latestMetadataVersion 메타데이터가 아직 없으면 null
 * @param latestBookFile        완성 파일이 아직 없으면 null
 */
public record ProjectDetail(
        long id,
        String name,
        String bookTitle,
        String author,
        String publisher,
        String isbn,
        String coverUrl,
        ProjectStatus status,
        Progress progress,
        UserRef owner,
        PageCounts pageCounts,
        ProjectJob currentJob,
        Integer latestMetadataVersion,
        LatestBookFile latestBookFile,
        UserRef finalApprovedBy,
        OffsetDateTime finalApprovedAt,
        OffsetDateTime createdAt,
        OffsetDateTime updatedAt) {
}
