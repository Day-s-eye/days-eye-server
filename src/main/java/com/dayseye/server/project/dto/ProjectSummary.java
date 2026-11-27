package com.dayseye.server.project.dto;

import com.dayseye.server.user.dto.UserRef;
import java.time.OffsetDateTime;

/**
 * 프로젝트 목록의 한 줄. 진행 상태·진행률은 책마다 있어 여기에는 책 수만 준다.
 *
 * @param bookCount          들어 있는 책 수 (삭제된 책 제외)
 * @param completedBookCount 그중 완료(COMPLETED)된 책 수
 */
public record ProjectSummary(
        long id,
        String name,
        int bookCount,
        int completedBookCount,
        UserRef owner,
        OffsetDateTime createdAt,
        OffsetDateTime updatedAt) {
}
