package com.dayseye.server.book.service;

import com.dayseye.server.book.domain.Book;
import com.dayseye.server.book.dto.BookCreateRequest;
import com.dayseye.server.book.dto.BookDetail;
import com.dayseye.server.book.dto.BookJob;
import com.dayseye.server.book.dto.BookList;
import com.dayseye.server.book.dto.BookSummary;
import com.dayseye.server.book.dto.BookUpdate;
import com.dayseye.server.book.dto.CoverResponse;
import com.dayseye.server.book.dto.LatestBookFile;
import com.dayseye.server.book.dto.PageCounts;
import com.dayseye.server.book.repository.BookRepository;
import com.dayseye.server.common.error.BusinessException;
import com.dayseye.server.common.error.ErrorCode;
import com.dayseye.server.common.security.AuthUser;
import com.dayseye.server.common.storage.ImageFile;
import com.dayseye.server.common.storage.StorageService;
import com.dayseye.server.common.util.UtcTime;
import com.dayseye.server.job.domain.JobStatus;
import com.dayseye.server.job.repository.JobRepository;
import com.dayseye.server.job.service.JobService;
import com.dayseye.server.page.domain.PageStatus;
import com.dayseye.server.page.repository.PageCountRepository;
import com.dayseye.server.production.repository.ProductionQueryRepository;
import com.dayseye.server.project.domain.Project;
import com.dayseye.server.project.repository.ProjectRepository;
import com.dayseye.server.user.domain.User;
import com.dayseye.server.user.domain.UserRole;
import com.dayseye.server.user.dto.UserRef;
import com.dayseye.server.user.repository.UserRepository;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * 책: 추가, 목록, 상세, 도서 정보 수정, 삭제(삭제 표시), 표지 업로드.
 * 권한 (역할 검사는 컨트롤러의 @PreAuthorize, 주인 확인은 여기서. 주인 = 프로젝트 주인)
 * - 목록·상세: 주인, 관리자 / 추가·수정·표지: 주인만 / 삭제: 주인 또는 관리자 (완료된 도서는 관리자만)
 * 바꾸는 API는 프로젝트 행 → 책 행 순서로 FOR UPDATE 잠근다 (잠금 순서 projects → books → pages → jobs).
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class BookService {

    /** currentJob으로 보여 줄 작업 상태 (DONE·CANCELED면 null) */
    private static final Set<JobStatus> VISIBLE_JOB_STATUSES = EnumSet.of(JobStatus.PENDING, JobStatus.RUNNING, JobStatus.FAILED);

    private final BookAccess access;
    private final BookRepository bookRepository;
    private final ProjectRepository projectRepository;
    private final UserRepository userRepository;
    private final PageCountRepository pageCountRepository;
    private final JobRepository jobRepository;
    private final ProductionQueryRepository productionQueryRepository;
    private final JobService jobService;
    private final StorageService storage;
    private final Clock clock;

    /** 책 추가: 주인만. 프로젝트 행을 잠근 채로 넣는다 (그사이 프로젝트가 삭제되지 않게) */
    @Transactional
    public BookDetail create(AuthUser user, long projectId, BookCreateRequest request) {
        Project project = projectRepository.findActiveForUpdate(projectId)
                .orElseThrow(() -> new BusinessException(ErrorCode.PROJECT_NOT_FOUND));
        if (!project.isOwnedBy(user.userId())) {
            throw new BusinessException(ErrorCode.FORBIDDEN);
        }
        Book book = bookRepository.save(Book.create(project.getId(), request.title(), request.author(),
                request.publisher(), request.isbn(), request.publishYear(), UtcTime.now(clock)));
        log.info("책 추가 projectId={} bookId={}", project.getId(), book.getId());
        return detail(book, project);
    }

    /** 책 목록: 주인·관리자. 추가한 순서로 전부 */
    @Transactional(readOnly = true)
    public BookList list(AuthUser user, long projectId) {
        Project project = projectRepository.findActive(projectId)
                .orElseThrow(() -> new BusinessException(ErrorCode.PROJECT_NOT_FOUND));
        BookAccess.checkViewer(user, project);
        return new BookList(summaries(bookRepository.findActiveByProjectId(projectId)));
    }

    @Transactional(readOnly = true)
    public BookDetail get(AuthUser user, long bookId) {
        BookAccess.ViewedBook viewed = access.findForViewer(user, bookId);
        return detail(viewed.book(), viewed.project());
    }

    /** 도서 정보 수정: 주인만, 완료된 책은 409. 보낸 필드만 바꾼다. 동시에 고치면 나중 요청이 이긴다 */
    @Transactional
    public BookDetail update(AuthUser user, long bookId, BookUpdate update) {
        BookAccess.LockedBook locked = access.lockForOwner(user, bookId);
        Book book = locked.book();
        if (book.isCompleted()) {
            throw new BusinessException(ErrorCode.INVALID_STATE);
        }
        LocalDateTime now = UtcTime.now(clock);
        if (update.title() != null) {
            book.changeTitle(update.title().value(), now);
        }
        if (update.author() != null) {
            book.changeAuthor(update.author().value(), now);
        }
        if (update.publisher() != null) {
            book.changePublisher(update.publisher().value(), now);
        }
        if (update.isbn() != null) {
            book.changeIsbn(update.isbn().value(), now);
        }
        if (update.publishYear() != null) {
            book.changePublishYear(update.publishYear().value(), now);
        }
        return detail(book, locked.project());
    }

    /**
     * 삭제: 실제로 지우지 않고 deleted_at 기록 + 이 책의 대기·진행 중 작업 취소를 한 트랜잭션으로.
     * 주인 또는 관리자. 완료된 도서는 관리자만 (도서관 자산). S3 파일은 바로 지우지 않는다.
     */
    @Transactional
    public void delete(AuthUser user, long bookId) {
        BookAccess.LockedBook locked = access.lock(bookId, ErrorCode.BOOK_NOT_FOUND);
        boolean admin = user.hasRole(UserRole.ADMIN);
        if (!admin && !locked.project().isOwnedBy(user.userId())) {
            throw new BusinessException(ErrorCode.FORBIDDEN);
        }
        Book book = locked.book();
        if (book.hasBeenApproved() && !admin) {
            throw BusinessException.withField(ErrorCode.INVALID_STATE, "status", "완료된 도서는 관리자만 삭제할 수 있습니다");
        }
        LocalDateTime now = UtcTime.now(clock);
        book.markDeleted(now);
        int canceled = jobService.cancelActiveJobsOfBooks(List.of(book.getId()), now);
        log.info("책 삭제 표시 bookId={} 취소한 작업={}", book.getId(), canceled);
    }

    /**
     * 책을 다른 프로젝트로 옮기기: 주인만 (옮길 책과 받을 프로젝트 모두). 전부 옮기거나 하나도 옮기지 않는다.
     * 잠금: 관련 프로젝트 행을 id 순으로 → 책 행을 id 순으로. 이미 받을 프로젝트에 있는 책은 그대로 둔다.
     * 진행 상태와 관계없이 옮긴다 (페이지·작업·산출물은 책에 붙어 있음)
     */
    @Transactional
    public void move(AuthUser user, long targetProjectId, List<Long> requestedBookIds) {
        TreeSet<Long> bookIds = new TreeSet<>(requestedBookIds);
        if (bookIds.size() != requestedBookIds.size()) {
            throw BusinessException.withField(ErrorCode.INVALID_INPUT, "bookIds", "중복된 책이 있습니다");
        }
        Map<Long, Long> projectOfBook = new HashMap<>();
        for (Object[] row : bookRepository.findProjectIdsByIds(bookIds)) {
            projectOfBook.put((Long) row[0], (Long) row[1]);
        }
        TreeSet<Long> projectIds = new TreeSet<>(projectOfBook.values());
        projectIds.add(targetProjectId);

        Map<Long, Project> projects = new HashMap<>();
        for (long projectId : projectIds) {
            projectRepository.findActiveForUpdate(projectId).ifPresent(p -> projects.put(p.getId(), p));
        }
        Project target = projects.get(targetProjectId);
        if (target == null) {
            throw new BusinessException(ErrorCode.PROJECT_NOT_FOUND);
        }
        List<Book> books = new ArrayList<>();
        for (long bookId : bookIds) {
            Book book = bookRepository.findActiveForUpdate(bookId).orElseThrow(() -> new BusinessException(ErrorCode.BOOK_NOT_FOUND));
            if (!projects.containsKey(book.getProjectId())) {
                throw new BusinessException(ErrorCode.INVALID_STATE); // 잠그는 사이 다른 프로젝트로 옮겨짐
            }
            books.add(book);
        }
        boolean allOwned = projects.values().stream().allMatch(p -> p.isOwnedBy(user.userId()));
        if (!allOwned) {
            throw new BusinessException(ErrorCode.FORBIDDEN);
        }

        LocalDateTime now = UtcTime.now(clock);
        int moved = 0;
        for (Book book : books) {
            if (book.getProjectId() != targetProjectId) {
                book.moveTo(targetProjectId, now);
                moved++;
            }
        }
        log.info("책 프로젝트 이동 projectId={} 요청={}권 옮김={}권", targetProjectId, books.size(), moved);
    }

    /**
     * 표지 교체: 주인만, 완료된 책은 409. 키는 books/{id}/cover.{jpg|png} (같은 형식이면 덮어씀).
     * 형식이 바뀌어 키가 달라지면 예전 파일은 커밋된 뒤에 지운다.
     */
    @Transactional
    public CoverResponse uploadCover(AuthUser user, long bookId, ImageFile image) {
        Book book = access.lockForOwner(user, bookId).book();
        if (book.isCompleted()) {
            throw new BusinessException(ErrorCode.INVALID_STATE);
        }
        String key = "books/" + book.getId() + "/cover." + image.extension();
        storage.put(key, image.bytes(), image.contentType());

        String oldKey = book.getCoverKey();
        book.changeCover(key, UtcTime.now(clock));
        if (oldKey != null && !oldKey.equals(key)) {
            deleteAfterCommit(oldKey);
        }
        return new CoverResponse(storage.presignGet(key).url());
    }

    /**
     * 표지 지우기: 주인만, 완료된 책은 409 (교체와 같은 규칙). 표지가 없어도 성공. S3 파일은 커밋된 뒤에 지운다.
     */
    @Transactional
    public void deleteCover(AuthUser user, long bookId) {
        Book book = access.lockForOwner(user, bookId).book();
        if (book.isCompleted()) {
            throw new BusinessException(ErrorCode.INVALID_STATE);
        }
        String oldKey = book.getCoverKey();
        if (oldKey == null) {
            return;
        }
        book.removeCover(UtcTime.now(clock));
        deleteAfterCommit(oldKey);
        log.info("표지 삭제 bookId={}", book.getId());
    }

    /** 책 목록 항목들 (진행률을 한 번의 GROUP BY로 센다) */
    public List<BookSummary> summaries(List<Book> books) {
        Map<Long, Map<PageStatus, Integer>> counts = pageCountRepository.countByStatus(books.stream().map(Book::getId).toList());
        return books.stream()
                .map(b -> new BookSummary(b.getId(), b.getProjectId(), b.getTitle(), b.getAuthor(), b.getPublisher(),
                        b.getPublishYear(), coverUrl(b), b.getStatus(), PageCounts.of(counts.get(b.getId())).progress(),
                        UtcTime.toSeoul(b.getCreatedAt()), UtcTime.toSeoul(b.getUpdatedAt())))
                .toList();
    }

    /** 책 상세 응답 (단계 API의 응답에도 쓴다) */
    public BookDetail detail(Book b, Project project) {
        PageCounts counts = PageCounts.of(pageCountRepository.countByStatus(List.of(b.getId())).get(b.getId()));
        BookJob currentJob = jobRepository.findLatestBookJob(b.getId())
                .filter(job -> VISIBLE_JOB_STATUSES.contains(job.status()))
                .map(job -> new BookJob(job.type(), job.status(), job.status() == JobStatus.FAILED ? job.lastError() : null))
                .orElse(null);
        LatestBookFile bookFile = productionQueryRepository.findLatestBookFile(b.getId())
                .map(f -> new LatestBookFile(f.version(), f.format(), UtcTime.toSeoul(f.createdAt())))
                .orElse(null);
        // 주인이 최종 승인자인 경우가 기본이라 같은 id가 두 번 나올 수 있다 (Set.of는 중복이면 예외)
        Set<Long> userIds = new HashSet<>();
        userIds.add(project.getOwnerId());
        if (b.getFinalApprovedBy() != null) {
            userIds.add(b.getFinalApprovedBy());
        }
        Map<Long, UserRef> users = userRepository.findAllById(userIds).stream()
                .collect(Collectors.toMap(User::getId, u -> new UserRef(u.getId(), u.getName()), (x, y) -> x));
        return new BookDetail(b.getId(), project.getId(), project.getName(), b.getTitle(), b.getAuthor(), b.getPublisher(),
                b.getPublishYear(), b.getIsbn(), coverUrl(b), b.getStatus(), counts.progress(), users.get(project.getOwnerId()), counts, currentJob,
                productionQueryRepository.findLatestMetadataVersion(b.getId()).orElse(null), bookFile,
                b.getFinalApprovedBy() == null ? null : users.get(b.getFinalApprovedBy()),
                UtcTime.toSeoul(b.getFinalApprovedAt()), UtcTime.toSeoul(b.getCreatedAt()), UtcTime.toSeoul(b.getUpdatedAt()));
    }

    private String coverUrl(Book b) {
        return b.getCoverKey() == null ? null : storage.presignGet(b.getCoverKey()).url();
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
}
