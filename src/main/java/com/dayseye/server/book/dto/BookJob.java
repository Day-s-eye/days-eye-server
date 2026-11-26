package com.dayseye.server.project.dto;

import com.dayseye.server.job.domain.JobStatus;
import com.dayseye.server.job.domain.JobType;

/**
 * 진행 중이거나 마지막으로 실패한 책 단위 작업 (METADATA, HWP_EXPORT).
 *
 * @param lastError 실패했을 때 사유 (FAILED일 때만, 아니면 null)
 */
public record ProjectJob(JobType type, JobStatus status, String lastError) {
}
