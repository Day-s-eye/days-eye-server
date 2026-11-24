package com.dayseye.server.admin.service;

import com.dayseye.server.admin.dto.AdminJob;
import com.dayseye.server.admin.dto.AdminJobPage;
import com.dayseye.server.admin.dto.AdminStats;
import com.dayseye.server.admin.repository.AdminJobRepository;
import com.dayseye.server.admin.repository.AdminJobRepository.JobRow;
import com.dayseye.server.common.error.BusinessException;
import com.dayseye.server.common.error.ErrorCode;
import com.dayseye.server.common.util.UtcTime;
import com.dayseye.server.job.domain.JobStatus;
import com.dayseye.server.job.domain.JobType;
import com.dayseye.server.job.repository.JobRepository;
import com.dayseye.server.job.repository.JobRepository.JobTarget;
import com.dayseye.server.page.domain.Page;
import com.dayseye.server.page.domain.PageStatus;
import com.dayseye.server.page.repository.PageRepository;
import com.dayseye.server.project.domain.Project;
import com.dayseye.server.project.domain.ProjectStatus;
import com.dayseye.server.project.repository.ProjectRepository;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 관리자: 작업 목록(시도 이력 포함), 실패 작업 재처리, 전체 현황. 삭제된 프로젝트의 작업은 없는 것으로 (404).
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AdminJobService {

    private final AdminJobRepository adminJobRepository;
    private final JobRepository jobRepository;
    private final ProjectRepository projectRepository;
    private final PageRepository pageRepository;
    private final Clock clock;

    @Transactional(readOnly = true)
    public AdminJobPage list(JobStatus status, JobType type, Long projectId, int page, int size) {
        List<JobRow> rows = adminJobRepository.search(status, type, projectId, page, size);
        Map<Long, List<com.dayseye.server.admin.dto.JobAttemptView>> history =
                adminJobRepository.attempts(rows.stream().map(JobRow::id).toList());
        List<AdminJob> items = rows.stream().map(r -> r.toView(history.getOrDefault(r.id(), List.of()))).toList();
        return new AdminJobPage(items, page, size, adminJobRepository.count(status, type, projectId));
    }

    /**
     * 재처리: FAILED만. 대상이 아직 그 작업을 기다릴 때만 (페이지 작업은 같은 사진이 현재 사진이고 다음 단계로 넘어가지 않았을 때,
     * 메타데이터는 METADATA_RUNNING일 때). HWP 변환 실패는 제작 담당자가 다시 변환을 요청하므로 받지 않는다.
     * 잠금 순서: 프로젝트 → 페이지 → 작업.
     */
    @Transactional
    public AdminJob retry(long adminId, long jobId) {
        JobRow row = adminJobRepository.find(jobId).orElseThrow(() -> new BusinessException(ErrorCode.JOB_NOT_FOUND));
        Project project = projectRepository.findActiveForUpdate(row.projectId())
                .orElseThrow(() -> new BusinessException(ErrorCode.JOB_NOT_FOUND));
        Page page = row.pageId() == null ? null : pageRepository.findByIdForUpdate(row.pageId()).orElse(null);
        JobTarget job = jobRepository.lockForRetry(jobId).orElseThrow(() -> new BusinessException(ErrorCode.JOB_NOT_FOUND));

        if (jobRepository.statusOf(jobId) != JobStatus.FAILED) {
            throw notRetryable("실패한 작업만 다시 처리할 수 있습니다");
        }
        switch (job.type()) {
            case HWP_EXPORT -> throw notRetryable("HWP 변환 실패는 제작 담당자가 다시 변환을 요청합니다");
            case METADATA -> {
                if (project.getStatus() != ProjectStatus.METADATA_RUNNING) {
                    throw notRetryable("프로젝트가 메타데이터 생성 단계가 아닙니다");
                }
            }
            case OCR, PROOFREAD -> {
                if (page == null || !Objects.equals(page.getCurrentImageId(), job.imageId())) {
                    throw notRetryable("이미 재촬영되어 다른 사진이 현재 사진입니다");
                }
                PageStatus waiting = job.type() == JobType.OCR ? PageStatus.UPLOADED : PageStatus.OCR_DONE;
                if (page.getStatus() != waiting) {
                    throw notRetryable("이미 다음 단계로 넘어간 페이지입니다");
                }
            }
        }

        LocalDateTime now = UtcTime.now(clock);
        try {
            jobRepository.requeueFailed(jobId, now);
        } catch (DuplicateKeyException e) {
            throw new BusinessException(ErrorCode.JOB_IN_PROGRESS);
        }
        if (page != null) {
            page.touch(now); // 폴링하는 화면이 실패 → 대기로 바뀐 것을 알도록
        }
        log.info("작업 재처리 jobId={} type={} 관리자={}", jobId, job.type(), adminId);
        JobRow updated = adminJobRepository.find(jobId).orElseThrow();
        return updated.toView(adminJobRepository.attempts(List.of(jobId)).getOrDefault(jobId, List.of()));
    }

    @Transactional(readOnly = true)
    public AdminStats stats() {
        AdminJobRepository.Counts counts = adminJobRepository.counts();
        return new AdminStats(counts.users(), counts.projects(), counts.jobs(), counts.totalPages(),
                UtcTime.toSeoul(UtcTime.now(clock)));
    }

    private static BusinessException notRetryable(String reason) {
        return BusinessException.withField(ErrorCode.JOB_NOT_RETRYABLE, "jobId", reason);
    }
}
