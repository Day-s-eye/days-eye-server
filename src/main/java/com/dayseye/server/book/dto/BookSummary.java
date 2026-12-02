package com.dayseye.server.book.dto;

import com.dayseye.server.book.domain.BookStatus;
import java.time.OffsetDateTime;

/**
 * 책 목록의 한 줄 (프로젝트 상세의 books, 책 목록).
 *
 * @param coverUrl 표지 presigned URL (5분 유효). 표지가 없으면 null
 */
public record BookSummary(
        long id,
        long projectId,
        String title,
        String author,
        String publisher,
        Integer publishYear,
        String coverUrl,
        BookStatus status,
        Progress progress,
        OffsetDateTime createdAt,
        OffsetDateTime updatedAt) {
}
