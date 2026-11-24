package com.dayseye.server.job.service;

import com.dayseye.server.job.domain.JobType;
import com.dayseye.server.job.repository.JobRepository;
import com.dayseye.server.job.repository.JobRepository.JobTarget;
import com.dayseye.server.page.domain.Page;
import com.dayseye.server.page.domain.PageStatus;
import com.dayseye.server.page.repository.PageRepository;
import com.dayseye.server.project.domain.Project;
import com.dayseye.server.project.repository.ProjectRepository;
import java.time.LocalDateTime;
import java.util.Objects;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 복구 스케줄러가 작업 하나씩 처리하는 트랜잭션. 잠금 순서는 projects → pages → jobs (API·워커와 같은 순서).
 * 잠근 뒤 조건을 다시 확인해서, 그사이 워커가 완료했거나 하트비트를 보낸 작업은 건드리지 않는다.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class JobRecoveryService {

    static final String HEARTBEAT_LOST = "워커 응답 없음 (하트비트 끊김)";

    private final JobRepository jobRepository;
    private final ProjectRepository projectRepository;
    private final PageRepository pageRepository;

    /** 하트비트가 끊긴 진행 중 작업을 다시 대기로. 시도 이력은 TIMEOUT으로 닫는다 */
    @Transactional
    public boolean releaseIfTimedOut(long jobId, LocalDateTime cutoffUtc, LocalDateTime nowUtc) {
        if (!jobRepository.lockIfTimedOut(jobId, cutoffUtc)) {
            return false;
        }
        jobRepository.releaseTimedOut(jobId, HEARTBEAT_LOST, nowUtc);
        log.warn("하트비트가 끊긴 작업을 다시 대기로 jobId={}", jobId);
        return true;
    }

    /**
     * 시도 횟수를 다 쓴 대기 작업을 FAILED로 확정하고 후처리 (CLAUDE.md 상태 전이):
     * - HWP_EXPORT: 프로젝트 CONVERTING → METADATA_REVIEW (제작 담당자가 다시 변환 요청)
     * - METADATA: 프로젝트는 METADATA_RUNNING 그대로 (관리자가 재처리)
     * - PROOFREAD: 페이지가 OCR_DONE이면 OCR 결과를 넘겨 PROOF_DONE + proof_skipped (AI-005)
     * - OCR: 페이지 상태는 그대로 (관리자가 재처리), 폴링 화면이 알도록 updated_at 갱신
     *
     * @return 확정한 실패 (그사이 조건이 바뀌었으면 비어 있음)
     */
    @Transactional
    public Optional<FailedJob> failIfExhausted(JobTarget target, LocalDateTime nowUtc) {
        Optional<Project> project = projectRepository.findActiveForUpdate(target.projectId());
        Page page = target.pageId() == null ? null : pageRepository.findByIdForUpdate(target.pageId()).orElse(null);
        Optional<String> lastError = jobRepository.lockIfExhausted(target.id());
        if (lastError.isEmpty()) {
            return Optional.empty();
        }
        jobRepository.markFailed(target.id(), nowUtc);

        boolean proofSkipped = false;
        if (target.type() == JobType.HWP_EXPORT) {
            project.ifPresent(p -> p.conversionFailed(nowUtc));
        } else if (page != null) {
            boolean currentImage = Objects.equals(page.getCurrentImageId(), target.imageId());
            if (target.type() == JobType.PROOFREAD && currentImage && page.getStatus() == PageStatus.OCR_DONE) {
                page.skipProofreading(nowUtc);
                proofSkipped = true;
            } else {
                page.touch(nowUtc);
            }
        }
        log.warn("작업 실패 확정 jobId={} type={} projectId={} pageId={} 교열 건너뜀={}",
                target.id(), target.type(), target.projectId(), target.pageId(), proofSkipped);
        return Optional.of(new FailedJob(target.projectId(), target.type(), page == null ? null : page.getSeq(),
                lastError.get(), proofSkipped));
    }

    /**
     * 확정한 실패 한 건.
     *
     * @param seq          페이지 작업이면 순번
     * @param proofSkipped 교열 실패를 OCR 결과로 넘겼는지 (이 경우 서비스가 계속 진행되므로 메일을 보내지 않는다)
     */
    public record FailedJob(long projectId, JobType type, Integer seq, String lastError, boolean proofSkipped) {
    }
}
