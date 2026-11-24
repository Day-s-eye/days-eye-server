package com.dayseye.server.page.dto;

import com.dayseye.server.job.domain.JobStatus;
import com.dayseye.server.job.domain.JobType;

/**
 * 페이지의 OCR·교열 작업 중 진행 중(PENDING, RUNNING)이거나 마지막으로 실패한(FAILED) 것. 없으면 응답에 null.
 *
 * @param lastError FAILED일 때 사유, 그 외 null
 */
public record PageJob(JobType type, JobStatus status, String lastError) {
}
