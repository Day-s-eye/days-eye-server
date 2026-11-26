package com.dayseye.server.project.service;

import com.dayseye.server.common.error.BusinessException;
import com.dayseye.server.common.error.ErrorCode;
import com.dayseye.server.common.security.AuthUser;
import com.dayseye.server.common.storage.ImageFile;
import com.dayseye.server.common.storage.StorageService;
import com.dayseye.server.common.util.LikePattern;
import com.dayseye.server.common.util.UtcTime;
import com.dayseye.server.job.domain.JobStatus;
import com.dayseye.server.job.repository.JobRepository;
import com.dayseye.server.job.service.JobService;
import com.dayseye.server.page.domain.PageStatus;
import com.dayseye.server.page.repository.PageCountRepository;
import com.dayseye.server.production.repository.ProductionQueryRepository;
import com.dayseye.server.project.domain.Project;
import com.dayseye.server.project.domain.ProjectStatus;
import com.dayseye.server.project.dto.CoverResponse;
import com.dayseye.server.project.dto.LatestBookFile;
import com.dayseye.server.project.dto.PageCounts;
import com.dayseye.server.project.dto.ProjectCreateRequest;
import com.dayseye.server.project.dto.ProjectDetail;
import com.dayseye.server.project.dto.ProjectJob;
import com.dayseye.server.project.dto.ProjectPage;
import com.dayseye.server.project.dto.ProjectSummary;
import com.dayseye.server.project.dto.ProjectUpdate;
import com.dayseye.server.project.repository.ProjectRepository;
import com.dayseye.server.user.domain.User;
import com.dayseye.server.user.domain.UserRole;
import com.dayseye.server.user.dto.UserRef;
import com.dayseye.server.user.repository.UserRepository;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * 프로젝트: 생성, 목록, 상세, 도서 정보 수정, 삭제(삭제 표시), 표지 업로드.
 * 권한 (역할 검사는 컨트롤러의 @PreAuthorize, 주인 확인은 여기서)
 * - 목록: 제작 담당자는 자기 프로젝트만, 관리자는 전체 (1차는 단일 기관 전제)
 * - 상세: 주인, 관리자 / 수정·표지: 주인만 / 삭제: 주인 또는 관리자 (완료된 도서는 관리자만)
 * 바꾸는 API는 프로젝트 행을 먼저 FOR UPDATE로 잠근다 (잠금 순서 projects → pages → jobs).
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ProjectService {

    /** currentJob으로 보여 줄 작업 상태 (DONE·CANCELED면 null) */
    private static final Set<JobStatus> VISIBLE_JOB_STATUSES = EnumSet.of(JobStatus.PENDING, JobStatus.RUNNING, JobStatus.FAILED);

    private final ProjectRepository projectRepository;
    private final UserRepository userRepository;
    private final PageCountRepository pageCountRepository;
    private final JobRepository jobRepository;
    private final ProductionQueryRepository productionQueryRepository;
    private final JobService jobService;
    private final StorageService storage;
    private final Clock clock;

    @Transactional
    public ProjectDetail create(AuthUser user, ProjectCreateRequest request) {
        Project project = projectRepository.save(Project.create(user.userId(), request.name(), request.bookTitle(),
                request.author(), request.publisher(), request.isbn(), UtcTime.now(clock)));
        return detail(project);
    }

    @Transactional(readOnly = true)
    public ProjectPage list(AuthUser user, ProjectSearch search) {
        Long ownerId = user.hasRole(UserRole.PRODUCER) ? user.userId() : null;
        Sort.Direction direction = search.ascending() ? Sort.Direction.ASC : Sort.Direction.DESC;
        Sort sort = Sort.by(direction, search.sortProperty()).and(Sort.by(direction, "id"));
        Page<Project> result = projectRepository.search(ownerId, search.status(), LikePattern.contains(search.q()),
                PageRequest.of(search.page(), search.size(), sort));

        List<Project> projects = result.getContent();
        Map<Long, Map<PageStatus, Integer>> counts = pageCountRepository.countByStatus(
                projects.stream().map(Project::getId).toList());
        Map<Long, UserRef> owners = userRefs(projects.stream().map(Project::getOwnerId).collect(Collectors.toSet()));
        List<ProjectSummary> items = projects.stream()
                .map(p -> summary(p, PageCounts.of(counts.get(p.getId())), owners.get(p.getOwnerId())))
                .toList();
        return new ProjectPage(items, search.page(), search.size(), result.getTotalElements());
    }

    @Transactional(readOnly = true)
    public ProjectDetail get(AuthUser user, long projectId) {
        Project project = projectRepository.findActive(projectId).orElseThrow(ProjectService::notFound);
        boolean canView = user.hasRole(UserRole.ADMIN) || project.isOwnedBy(user.userId());
        if (!canView) {
            throw new BusinessException(ErrorCode.FORBIDDEN);
        }
        return detail(project);
    }

    /** 도서 정보 수정: 주인만, 완료된 도서는 409. 보낸 필드만 바꾼다. 동시에 고치면 나중 요청이 이긴다 */
    @Transactional
    public ProjectDetail update(AuthUser user, long projectId, ProjectUpdate update) {
        Project project = lockForOwner(user, projectId);
        if (project.isCompleted()) {
            throw new BusinessException(ErrorCode.INVALID_STATE);
        }
        LocalDateTime now = UtcTime.now(clock);
        if (update.name() != null) {
            project.rename(update.name().value(), now);
        }
        if (update.bookTitle() != null) {
            project.changeBookTitle(update.bookTitle().value(), now);
        }
        if (update.author() != null) {
            project.changeAuthor(update.author().value(), now);
        }
        if (update.publisher() != null) {
            project.changePublisher(update.publisher().value(), now);
        }
        if (update.isbn() != null) {
            project.changeIsbn(update.isbn().value(), now);
        }
        return detail(project);
    }

    /**
     * 삭제: 실제로 지우지 않고 deleted_at 기록 + 대기·진행 중 작업 취소를 한 트랜잭션으로.
     * 완료된 도서는 관리자만 (도서관 자산). S3 파일은 바로 지우지 않는다.
     */
    @Transactional
    public void delete(AuthUser user, long projectId) {
        Project project = projectRepository.findActiveForUpdate(projectId).orElseThrow(ProjectService::notFound);
        boolean admin = user.hasRole(UserRole.ADMIN);
        if (!admin && !project.isOwnedBy(user.userId())) {
            throw new BusinessException(ErrorCode.FORBIDDEN);
        }
        if (project.isCompleted() && !admin) {
            throw BusinessException.withField(ErrorCode.INVALID_STATE, "status", "완료된 도서는 관리자만 삭제할 수 있습니다");
        }
        LocalDateTime now = UtcTime.now(clock);
        project.markDeleted(now);
        int canceled = jobService.cancelActiveJobsOfProject(project.getId(), now);
        log.info("프로젝트 삭제 표시 projectId={} 취소한 작업={}", project.getId(), canceled);
    }

    /**
     * 표지 교체: 주인만, 완료된 도서는 409. 키는 projects/{id}/cover.{jpg|png} (같은 형식이면 덮어씀).
     * 형식이 바뀌어 키가 달라지면 예전 파일은 커밋된 뒤에 지운다.
     */
    @Transactional
    public CoverResponse uploadCover(AuthUser user, long projectId, ImageFile image) {
        Project project = lockForOwner(user, projectId);
        if (project.isCompleted()) {
            throw new BusinessException(ErrorCode.INVALID_STATE);
        }
        String key = "projects/" + project.getId() + "/cover." + image.extension();
        storage.put(key, image.bytes(), image.contentType());

        String oldKey = project.getCoverKey();
        project.changeCover(key, UtcTime.now(clock));
        if (oldKey != null && !oldKey.equals(key)) {
            deleteAfterCommit(oldKey);
        }
        return new CoverResponse(storage.presignGet(key).url());
    }

    private Project lockForOwner(AuthUser user, long projectId) {
        Project project = projectRepository.findActiveForUpdate(projectId).orElseThrow(ProjectService::notFound);
        if (!project.isOwnedBy(user.userId())) {
            throw new BusinessException(ErrorCode.FORBIDDEN);
        }
        return project;
    }

    private ProjectSummary summary(Project p, PageCounts counts, UserRef owner) {
        return new ProjectSummary(p.getId(), p.getName(), p.getBookTitle(), p.getAuthor(), p.getPublisher(), coverUrl(p),
                p.getStatus(), counts.progress(), owner, UtcTime.toSeoul(p.getCreatedAt()), UtcTime.toSeoul(p.getUpdatedAt()));
    }

    /** 프로젝트 상세 응답 (단계 API의 응답에도 쓴다) */
    public ProjectDetail detail(Project p) {
        PageCounts counts = PageCounts.of(pageCountRepository.countByStatus(List.of(p.getId())).get(p.getId()));
        ProjectJob currentJob = jobRepository.findLatestBookJob(p.getId())
                .filter(job -> VISIBLE_JOB_STATUSES.contains(job.status()))
                .map(job -> new ProjectJob(job.type(), job.status(), job.status() == JobStatus.FAILED ? job.lastError() : null))
                .orElse(null);
        LatestBookFile bookFile = productionQueryRepository.findLatestBookFile(p.getId())
                .map(f -> new LatestBookFile(f.version(), f.format(), UtcTime.toSeoul(f.createdAt())))
                .orElse(null);
        // 주인이 최종 승인자인 경우가 기본이라 같은 id가 두 번 나올 수 있다 (Set.of는 중복이면 예외)
        Set<Long> userIds = new HashSet<>();
        userIds.add(p.getOwnerId());
        if (p.getFinalApprovedBy() != null) {
            userIds.add(p.getFinalApprovedBy());
        }
        Map<Long, UserRef> users = userRefs(userIds);
        return new ProjectDetail(p.getId(), p.getName(), p.getBookTitle(), p.getAuthor(), p.getPublisher(), p.getIsbn(),
                coverUrl(p), p.getStatus(), counts.progress(), users.get(p.getOwnerId()), counts, currentJob,
                productionQueryRepository.findLatestMetadataVersion(p.getId()).orElse(null), bookFile,
                p.getFinalApprovedBy() == null ? null : users.get(p.getFinalApprovedBy()),
                UtcTime.toSeoul(p.getFinalApprovedAt()), UtcTime.toSeoul(p.getCreatedAt()), UtcTime.toSeoul(p.getUpdatedAt()));
    }

    private Map<Long, UserRef> userRefs(Set<Long> ids) {
        return userRepository.findAllById(ids).stream()
                .collect(Collectors.toMap(User::getId, u -> new UserRef(u.getId(), u.getName()), (a, b) -> a));
    }

    private String coverUrl(Project p) {
        return p.getCoverKey() == null ? null : storage.presignGet(p.getCoverKey()).url();
    }

    private void deleteAfterCommit(String key) {
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                try {
                    storage.delete(key);
                } catch (RuntimeException e) {
                    log.warn("예전 표지 파일을 지우지 못했습니다 key={}", key, e);
                }
            }
        });
    }

    private static BusinessException notFound() {
        return new BusinessException(ErrorCode.PROJECT_NOT_FOUND);
    }

    /** 목록 조건 (컨트롤러가 입력 검사를 마친 값) */
    public record ProjectSearch(String q, ProjectStatus status, String sort, String order, int page, int size) {

        private static final Map<String, String> SORT_PROPERTIES = Map.of(
                "updatedAt", "updatedAt", "createdAt", "createdAt", "name", "name", "bookTitle", "bookTitle");

        String sortProperty() {
            return SORT_PROPERTIES.getOrDefault(sort, "updatedAt");
        }

        boolean ascending() {
            return "asc".equals(order);
        }
    }
}
