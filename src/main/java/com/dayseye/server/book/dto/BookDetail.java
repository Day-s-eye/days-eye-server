package com.dayseye.server.book.dto;

import com.dayseye.server.book.domain.BookStatus;
import com.dayseye.server.user.dto.UserRef;
import java.time.OffsetDateTime;

/**
 * 책 상세 (추가·수정·단계 API 응답도 같은 모양). 목록 항목의 필드 + 아래 필드.
 *
 * @param owner                 프로젝트 주인
 * @param currentJob            가장 최근 책 단위 작업이 PENDING·RUNNING·FAILED면 그 작업, 아니면 null
 * @param latestMetadataVersion 메타데이터가 아직 없으면 null
 * @param latestBookFile        완성 파일이 아직 없으면 null
 */
public record BookDetail(
        long id,
        long projectId,
        String projectName,
        String title,
        String author,
        String publisher,
        Integer publishYear,
        String isbn,
        String coverUrl,
        BookStatus status,
        Progress progress,
        UserRef owner,
        PageCounts pageCounts,
        BookJob currentJob,
        Integer latestMetadataVersion,
        LatestBookFile latestBookFile,
        UserRef finalApprovedBy,
        OffsetDateTime finalApprovedAt,
        OffsetDateTime createdAt,
        OffsetDateTime updatedAt) {
}
