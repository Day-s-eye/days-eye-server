package com.dayseye.server.production.service;

import com.dayseye.server.common.error.BusinessException;
import com.dayseye.server.common.error.DetailedBusinessException;
import com.dayseye.server.common.error.ErrorCode;
import com.dayseye.server.common.security.AuthUser;
import com.dayseye.server.common.storage.StorageService;
import com.dayseye.server.common.storage.StorageService.PresignedUrl;
import com.dayseye.server.common.util.UtcTime;
import com.dayseye.server.job.domain.JobStatus;
import com.dayseye.server.job.domain.JobType;
import com.dayseye.server.job.service.JobService;
import com.dayseye.server.notification.domain.NotificationType;
import com.dayseye.server.notification.service.MailMessage;
import com.dayseye.server.notification.service.NotificationService;
import com.dayseye.server.page.domain.Page;
import com.dayseye.server.page.domain.PageStatus;
import com.dayseye.server.page.repository.PageRepository;
import com.dayseye.server.page.service.PageAccess;
import com.dayseye.server.production.domain.BookFile;
import com.dayseye.server.production.domain.ExportLog;
import com.dayseye.server.production.domain.FileFormat;
import com.dayseye.server.production.domain.MetadataVersion;
import com.dayseye.server.production.dto.ExportResponse;
import com.dayseye.server.production.dto.JobAccepted;
import com.dayseye.server.production.dto.PageRef;
import com.dayseye.server.production.dto.VerificationBlocking;
import com.dayseye.server.production.repository.BookFileRepository;
import com.dayseye.server.production.repository.ExportLogRepository;
import com.dayseye.server.production.repository.MetadataVersionRepository;
import com.dayseye.server.project.domain.Project;
import com.dayseye.server.project.domain.ProjectStatus;
import com.dayseye.server.project.dto.ProjectDetail;
import com.dayseye.server.project.dto.ProjectJob;
import com.dayseye.server.project.repository.ProjectRepository;
import com.dayseye.server.project.service.ProjectService;
import com.dayseye.server.user.domain.User;
import com.dayseye.server.user.repository.UserRepository;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 제작 단계 API: 검증 완료(→ METADATA 작업), HWP 변환 요청(→ HWP_EXPORT 작업), 최종 승인·되돌리기(관장), 내보내기.
 * 상태를 바꾸는 API는 프로젝트 행을 FOR UPDATE로 잠근 뒤 단계를 확인하고, 작업 등록까지 한 트랜잭션으로 한다.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ProductionService {

    /** 빈 순번 목록은 이 개수까지만 보여 준다 (순번에 상한이 없어 아주 큰 순번이 오면 목록이 끝없이 길어지므로) */
    static final int MAX_MISSING_SEQS = 1000;

    private static final String PREFIX = "[Day's eye] ";

    private final PageAccess access;
    private final ProjectRepository projectRepository;
    private final PageRepository pageRepository;
    private final MetadataVersionRepository metadataVersionRepository;
    private final BookFileRepository bookFileRepository;
    private final ExportLogRepository exportLogRepository;
    private final UserRepository userRepository;
    private final JobService jobService;
    private final ProjectService projectService;
    private final NotificationService notificationService;
    private final StorageService storage;
    private final Clock clock;

    /**
     * 검증 완료: 주인만, CAPTURING에서만. 페이지 없음·O 판정 안 된 페이지·재촬영 대기·빈 순번이 하나라도 있으면
     * 409 PAGES_NOT_VERIFIED + 목록. 통과하면 METADATA_RUNNING + METADATA 작업 등록 (이때부터 페이지 텍스트는 고정).
     * 프로젝트 행을 잠근 채로 확인하므로 그사이 업로드·재촬영이 끼어들지 못한다.
     */
    @Transactional
    public JobAccepted completeVerification(AuthUser user, long projectId) {
        Project project = access.lockProjectForOwner(user, projectId);
        access.requireCapturing(project);
        List<Page> pages = pageRepository.search(projectId, EnumSet.allOf(PageStatus.class), null);
        VerificationBlocking blocking = blockingOf(pages);
        if (blocking.isBlocked()) {
            throw new DetailedBusinessException(ErrorCode.PAGES_NOT_VERIFIED, List.of(), "blocking", blocking);
        }
        LocalDateTime now = UtcTime.now(clock);
        project.startMetadata(now);
        jobService.enqueue(JobType.METADATA, projectId, null, null, Map.of("pageCount", pages.size()), now);
        log.info("검증 완료 projectId={} 페이지 {}쪽, 메타데이터 작업 등록", projectId, pages.size());
        return new JobAccepted(project.getStatus(), new ProjectJob(JobType.METADATA, JobStatus.PENDING, null));
    }

    /**
     * HWP 변환 요청: 주인만, METADATA_REVIEW에서만, 메타데이터가 있어야 함(409 METADATA_NOT_READY).
     * CONVERTING + 최신 메타데이터 버전으로 HWP_EXPORT 작업 등록. 실패하면 스케줄러가 METADATA_REVIEW로 되돌리고 다시 요청할 수 있다.
     */
    @Transactional
    public JobAccepted buildBook(AuthUser user, long projectId) {
        Project project = access.lockProjectForOwner(user, projectId);
        if (project.getStatus() != ProjectStatus.METADATA_REVIEW) {
            throw new BusinessException(ErrorCode.INVALID_STATE);
        }
        MetadataVersion metadata = metadataVersionRepository.findFirstByProjectIdOrderByVersionDesc(projectId)
                .orElseThrow(() -> new BusinessException(ErrorCode.METADATA_NOT_READY));
        LocalDateTime now = UtcTime.now(clock);
        project.startConversion(now);
        jobService.enqueue(JobType.HWP_EXPORT, projectId, null, null,
                Map.of("metadataVersionId", metadata.getId(), "metadataVersion", metadata.getVersion()), now);
        log.info("변환 요청 projectId={} 메타데이터 v{}", projectId, metadata.getVersion());
        return new JobAccepted(project.getStatus(), new ProjectJob(JobType.HWP_EXPORT, JobStatus.PENDING, null));
    }

    /**
     * 최종 승인: 관장만(역할은 컨트롤러), FINAL_REVIEW에서만. 확인한 파일 버전이 최신이 아니면 409 BOOK_FILE_CHANGED.
     * 승인자·시각 기록 후 COMPLETED.
     */
    @Transactional
    public ProjectDetail approveBook(AuthUser user, long projectId, int bookFileVersion) {
        Project project = lockForFinalReview(projectId);
        BookFile latest = bookFileRepository.findFirstByProjectIdOrderByVersionDesc(projectId)
                .orElseThrow(() -> new BusinessException(ErrorCode.BOOK_FILE_NOT_FOUND));
        if (latest.getVersion() != bookFileVersion) {
            throw BusinessException.withField(ErrorCode.BOOK_FILE_CHANGED, "bookFileVersion",
                    "최신 파일 버전은 " + latest.getVersion() + "입니다");
        }
        project.approve(user.userId(), UtcTime.now(clock));
        log.info("최종 승인 projectId={} 파일 v{} 승인자={}", projectId, latest.getVersion(), user.userId());
        return projectService.detail(project);
    }

    /** 되돌리기: 관장만, FINAL_REVIEW에서만. METADATA_REVIEW로 바꾸고 사유를 제작 담당자에게 검수 요청 메일로 (DB에는 저장하지 않음) */
    @Transactional
    public ProjectDetail returnToReview(AuthUser user, long projectId, String reason) {
        Project project = lockForFinalReview(projectId);
        project.returnToReview(UtcTime.now(clock));
        User owner = userRepository.findById(project.getOwnerId()).orElseThrow();
        String reviewer = userRepository.findById(user.userId()).map(User::getName).orElse("관장");
        notificationService.send(NotificationType.REVIEW_REQUEST, owner.getId(), projectId, new MailMessage(owner.getEmail(),
                PREFIX + "다시 검수해 주세요: " + project.getName(), """
                %s님, '%s'(%s) 프로젝트가 최종 확인에서 검수 화면으로 되돌아왔습니다.

                고칠 내용 (%s):
                %s

                DAISY 구조를 고친 뒤 다시 HWP 변환을 요청해 주세요.
                """.formatted(owner.getName(), project.getName(), project.getBookTitle(), reviewer, reason)));
        log.info("검수 화면으로 되돌림 projectId={} 관장={}", projectId, user.userId());
        return projectService.detail(project);
    }

    /**
     * 내보내기: 주인·관장·관리자, COMPLETED에서만(409 NOT_COMPLETED). 승인된 최신 완성 파일의 5분짜리 다운로드 URL을 주고
     * 다운로드 기록(export_logs)을 남긴다. 파일이 없으면 404 BOOK_FILE_NOT_FOUND.
     */
    @Transactional
    public ExportResponse exportBook(AuthUser user, long projectId) {
        Project project = access.findProjectForViewer(user, projectId);
        if (!project.isCompleted()) {
            throw new BusinessException(ErrorCode.NOT_COMPLETED);
        }
        BookFile file = bookFileRepository.findFirstByProjectIdOrderByVersionDesc(projectId)
                .orElseThrow(() -> new BusinessException(ErrorCode.BOOK_FILE_NOT_FOUND));
        String fileName = safeFileName(project.getBookTitle()) + "." + extension(file.getFormat());
        PresignedUrl url = storage.presignDownload(file.getS3Key(), fileName);
        exportLogRepository.save(ExportLog.of(file.getId(), user.userId(), UtcTime.now(clock)));
        return new ExportResponse(url.url(), url.expiresAt(), fileName, file.getFormat(), file.getVersion());
    }

    private Project lockForFinalReview(long projectId) {
        Project project = projectRepository.findActiveForUpdate(projectId)
                .orElseThrow(() -> new BusinessException(ErrorCode.PROJECT_NOT_FOUND));
        if (project.getStatus() != ProjectStatus.FINAL_REVIEW) {
            throw new BusinessException(ErrorCode.INVALID_STATE);
        }
        return project;
    }

    static VerificationBlocking blockingOf(List<Page> pages) {
        List<PageRef> notVerified = new ArrayList<>();
        List<PageRef> retakeRequested = new ArrayList<>();
        Set<Integer> seqs = new HashSet<>();
        int maxSeq = 0;
        for (Page page : pages) {
            seqs.add(page.getSeq());
            maxSeq = Math.max(maxSeq, page.getSeq());
            PageRef ref = new PageRef(page.getId(), page.getSeq(), page.getStatus());
            if (page.getStatus() == PageStatus.RETAKE_REQUESTED) {
                retakeRequested.add(ref);
            } else if (page.getStatus() != PageStatus.VERIFIED) {
                notVerified.add(ref);
            }
        }
        List<Integer> missing = new ArrayList<>();
        for (int seq = 1; seq < maxSeq && missing.size() < MAX_MISSING_SEQS; seq++) {
            if (!seqs.contains(seq)) {
                missing.add(seq);
            }
        }
        return new VerificationBlocking(notVerified, retakeRequested, missing, pages.isEmpty());
    }

    private static String extension(FileFormat format) {
        return format == FileFormat.HWP ? "hwp" : "hwpx";
    }

    /** 파일 이름에 쓸 수 없는 문자(\ / : * ? " < > |, 줄바꿈)는 밑줄로 */
    private static String safeFileName(String title) {
        String cleaned = title.replaceAll("[\\\\/:*?\"<>|\\r\\n\\t]", "_").strip();
        return cleaned.isEmpty() ? "book" : cleaned;
    }
}
