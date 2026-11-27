package com.dayseye.server.project.dto;

import com.dayseye.server.book.dto.BookSummary;
import com.dayseye.server.user.dto.UserRef;
import java.time.OffsetDateTime;
import java.util.List;

/**
 * 프로젝트 상세 (생성·수정 응답도 같은 모양). 목록 항목의 필드 + 책 목록.
 *
 * @param books 들어 있는 책 (추가한 순서, 삭제된 책 제외)
 */
public record ProjectDetail(
        long id,
        String name,
        int bookCount,
        int completedBookCount,
        UserRef owner,
        OffsetDateTime createdAt,
        OffsetDateTime updatedAt,
        List<BookSummary> books) {
}
