package com.dayseye.server.admin.dto;

import com.dayseye.server.job.domain.JobStatus;
import com.dayseye.server.job.domain.JobType;
import java.time.OffsetDateTime;
import java.util.List;

/** 관리자 작업 목록의 한 줄 (시도 이력 포함) */
public record AdminJob(
        long id,
        JobType type,
        JobStatus status,
        long projectId,
        String projectName,
        long bookId,
        String bookTitle,
        Long pageId,
        Integer pageSeq,
        int attempts,
        int maxAttempts,
        String lastError,
        List<JobAttemptView> history,
        OffsetDateTime createdAt,
        OffsetDateTime startedAt,
        OffsetDateTime finishedAt) {
}
