package com.dayseye.server.project.service;

import com.dayseye.server.book.domain.Book;
import com.dayseye.server.book.repository.BookRepository;
import com.dayseye.server.book.service.BookAccess;
import com.dayseye.server.book.service.BookService;
import com.dayseye.server.common.error.BusinessException;
import com.dayseye.server.common.error.ErrorCode;
import com.dayseye.server.common.security.AuthUser;
import com.dayseye.server.common.util.LikePattern;
import com.dayseye.server.common.util.UtcTime;
import com.dayseye.server.job.service.JobService;
import com.dayseye.server.project.domain.Project;
import com.dayseye.server.project.dto.ProjectCreateRequest;
import com.dayseye.server.project.dto.ProjectDetail;
import com.dayseye.server.project.dto.ProjectPage;
import com.dayseye.server.project.dto.ProjectSummary;
import com.dayseye.server.project.repository.ProjectRepository;
import com.dayseye.server.user.domain.User;
import com.dayseye.server.user.domain.UserRole;
import com.dayseye.server.user.dto.UserRef;
import com.dayseye.server.user.repository.UserRepository;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.HashMap;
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

/**
 * 프로젝트(여러 권의 묶음): 생성, 목록, 상세(책 목록 포함), 이름 수정, 삭제(삭제 표시).
 * 권한 (역할 검사는 컨트롤러의 @PreAuthorize, 주인 확인은 여기서)
 * - 목록: 제작 담당자는 자기 프로젝트만, 관리자는 전체 (1차는 단일 기관 전제)
 * - 상세: 주인, 관리자 / 이름 수정: 주인만 / 삭제: 주인 또는 관리자 (완료된 책이 있으면 관리자만)
 * 바꾸는 API는 프로젝트 행을 먼저 FOR UPDATE로 잠근다 (잠금 순서 projects → books → pages → jobs).
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ProjectService {

    private final ProjectRepository projectRepository;
    private final BookRepository bookRepository;
    private final UserRepository userRepository;
    private final BookService bookService;
    private final JobService jobService;
    private final Clock clock;

    @Transactional
    public ProjectDetail create(AuthUser user, ProjectCreateRequest request) {
        Project project = projectRepository.save(Project.create(user.userId(), request.name(), UtcTime.now(clock)));
        return detail(project);
    }

    @Transactional(readOnly = true)
    public ProjectPage list(AuthUser user, ProjectSearch search) {
        Long ownerId = user.hasRole(UserRole.PRODUCER) ? user.userId() : null;
        Sort.Direction direction = search.ascending() ? Sort.Direction.ASC : Sort.Direction.DESC;
        Sort sort = Sort.by(direction, search.sortProperty()).and(Sort.by(direction, "id"));
        Page<Project> result = projectRepository.search(ownerId, LikePattern.contains(search.q()),
                PageRequest.of(search.page(), search.size(), sort));

        List<Project> projects = result.getContent();
        Map<Long, BookCounts> counts = bookCounts(projects.stream().map(Project::getId).toList());
        Map<Long, UserRef> owners = userRefs(projects.stream().map(Project::getOwnerId).collect(Collectors.toSet()));
        List<ProjectSummary> items = projects.stream()
                .map(p -> summary(p, counts.getOrDefault(p.getId(), BookCounts.NONE), owners.get(p.getOwnerId())))
                .toList();
        return new ProjectPage(items, search.page(), search.size(), result.getTotalElements());
    }

    @Transactional(readOnly = true)
    public ProjectDetail get(AuthUser user, long projectId) {
        Project project = projectRepository.findActive(projectId).orElseThrow(ProjectService::notFound);
        BookAccess.checkViewer(user, project);
        return detail(project);
    }

    /** 이름 수정: 주인만. 동시에 고치면 나중 요청이 이긴다 */
    @Transactional
    public ProjectDetail rename(AuthUser user, long projectId, String name) {
        Project project = projectRepository.findActiveForUpdate(projectId).orElseThrow(ProjectService::notFound);
        if (!project.isOwnedBy(user.userId())) {
            throw new BusinessException(ErrorCode.FORBIDDEN);
        }
        project.rename(name, UtcTime.now(clock));
        return detail(project);
    }

    /**
     * 삭제: 실제로 지우지 않고 deleted_at 기록 + 안의 모든 책의 대기·진행 중 작업 취소를 한 트랜잭션으로.
     * 완료된 책이 하나라도 있으면 관리자만 (도서관 자산). S3 파일은 바로 지우지 않는다.
     */
    @Transactional
    public void delete(AuthUser user, long projectId) {
        Project project = projectRepository.findActiveForUpdate(projectId).orElseThrow(ProjectService::notFound);
        boolean admin = user.hasRole(UserRole.ADMIN);
        if (!admin && !project.isOwnedBy(user.userId())) {
            throw new BusinessException(ErrorCode.FORBIDDEN);
        }
        boolean hasCompleted = bookRepository.findActiveByProjectId(projectId).stream().anyMatch(Book::hasBeenApproved);
        if (hasCompleted && !admin) {
            throw BusinessException.withField(ErrorCode.INVALID_STATE, "status", "완료된 책이 있는 프로젝트는 관리자만 삭제할 수 있습니다");
        }
        LocalDateTime now = UtcTime.now(clock);
        project.markDeleted(now);
        int canceled = jobService.cancelActiveJobsOfProject(project.getId(), now);
        log.info("프로젝트 삭제 표시 projectId={} 취소한 작업={}", project.getId(), canceled);
    }

    /** 프로젝트 상세 응답 (책 목록 포함) */
    public ProjectDetail detail(Project p) {
        List<Book> books = bookRepository.findActiveByProjectId(p.getId());
        int completed = (int) books.stream().filter(Book::isCompleted).count();
        UserRef owner = userRefs(Set.of(p.getOwnerId())).get(p.getOwnerId());
        return new ProjectDetail(p.getId(), p.getName(), books.size(), completed, owner,
                UtcTime.toSeoul(p.getCreatedAt()), UtcTime.toSeoul(p.getUpdatedAt()), bookService.summaries(books));
    }

    private ProjectSummary summary(Project p, BookCounts counts, UserRef owner) {
        return new ProjectSummary(p.getId(), p.getName(), counts.total(), counts.completed(), owner,
                UtcTime.toSeoul(p.getCreatedAt()), UtcTime.toSeoul(p.getUpdatedAt()));
    }

    private Map<Long, BookCounts> bookCounts(List<Long> projectIds) {
        Map<Long, BookCounts> result = new HashMap<>();
        if (projectIds.isEmpty()) {
            return result;
        }
        for (Object[] row : bookRepository.countByProject(projectIds)) {
            result.put(((Number) row[0]).longValue(),
                    new BookCounts(((Number) row[1]).intValue(), row[2] == null ? 0 : ((Number) row[2]).intValue()));
        }
        return result;
    }

    private Map<Long, UserRef> userRefs(Set<Long> ids) {
        return userRepository.findAllById(ids).stream()
                .collect(Collectors.toMap(User::getId, u -> new UserRef(u.getId(), u.getName()), (a, b) -> a));
    }

    private static BusinessException notFound() {
        return new BusinessException(ErrorCode.PROJECT_NOT_FOUND);
    }

    private record BookCounts(int total, int completed) {
        static final BookCounts NONE = new BookCounts(0, 0);
    }

    /** 목록 조건 (컨트롤러가 입력 검사를 마친 값) */
    public record ProjectSearch(String q, String sort, String order, int page, int size) {

        private static final Map<String, String> SORT_PROPERTIES = Map.of(
                "updatedAt", "updatedAt", "createdAt", "createdAt", "name", "name");

        String sortProperty() {
            return SORT_PROPERTIES.getOrDefault(sort, "updatedAt");
        }

        boolean ascending() {
            return "asc".equals(order);
        }
    }
}
