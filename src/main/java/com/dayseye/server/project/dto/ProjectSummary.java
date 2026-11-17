package com.dayseye.server.project.dto;

import com.dayseye.server.project.domain.ProjectStatus;
import com.dayseye.server.user.dto.UserRef;
import java.time.OffsetDateTime;

/**
 * 프로젝트 목록의 한 줄.
 *
 * @param coverUrl 표지 presigned URL (5분 유효). 표지가 없으면 null
 */
public record ProjectSummary(
        long id,
        String name,
        String bookTitle,
        String author,
        String publisher,
        String coverUrl,
        ProjectStatus status,
        Progress progress,
        UserRef owner,
        OffsetDateTime createdAt,
        OffsetDateTime updatedAt) {
}
