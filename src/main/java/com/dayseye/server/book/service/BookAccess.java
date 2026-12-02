package com.dayseye.server.book.service;

import com.dayseye.server.book.domain.Book;
import com.dayseye.server.book.domain.BookStatus;
import com.dayseye.server.book.repository.BookRepository;
import com.dayseye.server.common.error.BusinessException;
import com.dayseye.server.common.error.ErrorCode;
import com.dayseye.server.common.security.AuthUser;
import com.dayseye.server.project.domain.Project;
import com.dayseye.server.project.repository.ProjectRepository;
import com.dayseye.server.user.domain.UserRole;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 책 단위 API(책·페이지·검수·제작)의 공통 확인: 대상 찾기, 권한, 잠금.
 * - 주인은 프로젝트 주인. 보기: 주인, 관리자 / 바꾸기: 주인만 (역할은 컨트롤러 @PreAuthorize)
 * - 삭제된 책과 삭제된 프로젝트의 책은 없는 것으로 (404 BOOK_NOT_FOUND)
 * - 바꾸는 API의 잠금 순서: projects → books → pages → jobs (CLAUDE.md 확정된 구현 결정).
 *   잠그기 전에 엔티티를 읽어 두지 않는다 (읽어 두면 FOR UPDATE로 다시 읽어도 예전 값이 남음)
 */
@Component
@RequiredArgsConstructor
public class BookAccess {

    private final ProjectRepository projectRepository;
    private final BookRepository bookRepository;

    /** 바꾸기 전: 프로젝트 행 → 책 행 순서로 잠그고 주인인지 확인 */
    public LockedBook lockForOwner(AuthUser user, long bookId) {
        return lockForOwner(user, bookId, ErrorCode.BOOK_NOT_FOUND);
    }

    /** notFound: 책이 없을 때 돌려줄 오류 (페이지 API는 PAGE_NOT_FOUND) */
    public LockedBook lockForOwner(AuthUser user, long bookId, ErrorCode notFound) {
        LockedBook locked = lock(bookId, notFound);
        if (!locked.project().isOwnedBy(user.userId())) {
            throw new BusinessException(ErrorCode.FORBIDDEN);
        }
        return locked;
    }

    /** 프로젝트 행 → 책 행 순서로 잠근다 (권한 확인 없음: 주인 또는 관리자 확인은 부르는 쪽에서) */
    public LockedBook lock(long bookId, ErrorCode notFound) {
        long projectId = bookRepository.findProjectIdById(bookId).orElseThrow(() -> new BusinessException(notFound));
        Project project = projectRepository.findActiveForUpdate(projectId).orElseThrow(() -> new BusinessException(notFound));
        Book book = bookRepository.findActiveForUpdate(bookId).orElseThrow(() -> new BusinessException(notFound));
        return locked(Map.of(projectId, project), book);
    }

    /**
     * 두 책을 함께 바꿀 때 (사진 이동): 두 책의 프로젝트 행을 id 순으로 → 책 행을 id 순으로 잠그고 둘 다 주인인지 확인.
     * 같은 프로젝트면 한 번만 잠근다. firstNotFound·secondNotFound는 각 책이 없을 때 돌려줄 오류
     *
     * @return [first, second] 순서의 잠근 책
     */
    public List<LockedBook> lockPairForOwner(AuthUser user, long firstBookId, ErrorCode firstNotFound,
                                             long secondBookId, ErrorCode secondNotFound) {
        long firstProjectId = bookRepository.findProjectIdById(firstBookId).orElseThrow(() -> new BusinessException(firstNotFound));
        long secondProjectId = bookRepository.findProjectIdById(secondBookId).orElseThrow(() -> new BusinessException(secondNotFound));
        Map<Long, Project> projects = new HashMap<>();
        for (long projectId : new TreeSet<>(List.of(firstProjectId, secondProjectId))) {
            ErrorCode notFound = projectId == firstProjectId ? firstNotFound : secondNotFound;
            projects.put(projectId, projectRepository.findActiveForUpdate(projectId).orElseThrow(() -> new BusinessException(notFound)));
        }
        Map<Long, Book> books = new HashMap<>();
        for (long bookId : new TreeSet<>(List.of(firstBookId, secondBookId))) {
            ErrorCode notFound = bookId == firstBookId ? firstNotFound : secondNotFound;
            books.put(bookId, bookRepository.findActiveForUpdate(bookId).orElseThrow(() -> new BusinessException(notFound)));
        }
        LockedBook first = locked(projects, books.get(firstBookId));
        LockedBook second = locked(projects, books.get(secondBookId));
        if (!first.project().isOwnedBy(user.userId()) || !second.project().isOwnedBy(user.userId())) {
            throw new BusinessException(ErrorCode.FORBIDDEN);
        }
        return List.of(first, second);
    }

    /** 잠그는 사이 책이 다른 프로젝트로 옮겨졌으면 409 (잠근 프로젝트와 맞지 않음) */
    private static LockedBook locked(Map<Long, Project> projects, Book book) {
        Project project = projects.get(book.getProjectId());
        if (project == null) {
            throw new BusinessException(ErrorCode.INVALID_STATE);
        }
        return new LockedBook(project, book);
    }

    /** 보기: 책을 찾고 볼 수 있는지 확인 */
    public ViewedBook findForViewer(AuthUser user, long bookId) {
        return findForViewer(user, bookId, ErrorCode.BOOK_NOT_FOUND);
    }

    public ViewedBook findForViewer(AuthUser user, long bookId, ErrorCode notFound) {
        Book book = bookRepository.findActive(bookId).orElseThrow(() -> new BusinessException(notFound));
        Project project = projectRepository.findById(book.getProjectId()).orElseThrow(() -> new BusinessException(notFound));
        checkViewer(user, project);
        return new ViewedBook(project, book);
    }

    /** 보기 권한: 주인 또는 관리자 */
    public static void checkViewer(AuthUser user, Project project) {
        boolean canView = user.hasRole(UserRole.ADMIN) || project.isOwnedBy(user.userId());
        if (!canView) {
            throw new BusinessException(ErrorCode.FORBIDDEN);
        }
    }

    /** 촬영·검수 단계(CAPTURING)에서만 할 수 있는 작업. 검증 완료 뒤에는 409 INVALID_STATE */
    public static void requireCapturing(Book book) {
        requireStatus(book, BookStatus.CAPTURING);
    }

    public static void requireStatus(Book book, BookStatus status) {
        if (book.getStatus() != status) {
            throw new BusinessException(ErrorCode.INVALID_STATE);
        }
    }

    /** 잠근 프로젝트와 책 */
    public record LockedBook(Project project, Book book) {
    }

    /** 볼 수 있는 것을 확인한 프로젝트와 책 (잠그지 않음) */
    public record ViewedBook(Project project, Book book) {
    }
}
