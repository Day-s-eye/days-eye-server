package com.dayseye.server.page.service;

import com.dayseye.server.book.domain.Book;
import com.dayseye.server.book.service.BookAccess;
import com.dayseye.server.common.error.BusinessException;
import com.dayseye.server.common.error.ErrorCode;
import com.dayseye.server.common.security.AuthUser;
import com.dayseye.server.page.domain.Page;
import com.dayseye.server.page.repository.PageRepository;
import com.dayseye.server.project.domain.Project;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 페이지·검수 API의 공통 확인: 대상 찾기, 권한, 잠금.
 * - 보기(목록·상세·이력): 주인, 관리자 / 바꾸기(업로드·재촬영·판정·정정): 주인만 (역할은 컨트롤러 @PreAuthorize)
 * - 삭제된 책·프로젝트와 그 아래 페이지는 없는 것으로 (404)
 * - 바꾸는 API의 잠금 순서: projects → books → pages → jobs (CLAUDE.md 확정된 구현 결정)
 */
@Component
@RequiredArgsConstructor
public class PageAccess {

    private final BookAccess bookAccess;
    private final PageRepository pageRepository;

    /** 바꾸기 전: 페이지의 프로젝트 행 → 책 행 → 페이지 행 순서로 잠그고 주인인지 확인 */
    public LockedPage lockPageForOwner(AuthUser user, long pageId) {
        long bookId = pageRepository.findBookIdById(pageId).orElseThrow(PageAccess::pageNotFound);
        BookAccess.LockedBook locked = bookAccess.lockForOwner(user, bookId, ErrorCode.PAGE_NOT_FOUND);
        Page page = lockPage(pageId, bookId);
        return new LockedPage(locked.project(), locked.book(), page);
    }

    /**
     * 사진 이동 전: 페이지가 있는 책과 받을 책을 함께 잠근다 (프로젝트 id 순 → 책 id 순 → 페이지).
     * 받을 책이 지금 책과 같으면 400, 받을 책이 없으면 404 BOOK_NOT_FOUND
     */
    public MovingPage lockForMove(AuthUser user, long pageId, long targetBookId) {
        long bookId = pageRepository.findBookIdById(pageId).orElseThrow(PageAccess::pageNotFound);
        if (bookId == targetBookId) {
            throw BusinessException.withField(ErrorCode.INVALID_INPUT, "targetBookId", "지금 있는 책입니다");
        }
        List<BookAccess.LockedBook> locked = bookAccess.lockPairForOwner(user, bookId, ErrorCode.PAGE_NOT_FOUND,
                targetBookId, ErrorCode.BOOK_NOT_FOUND);
        Page page = lockPage(pageId, bookId);
        return new MovingPage(locked.get(0).book(), locked.get(1).book(), page);
    }

    /** 책을 잠근 다음 페이지 행을 잠근다. 그사이 다른 책으로 옮겨졌으면 409 (잠근 책과 맞지 않음) */
    private Page lockPage(long pageId, long lockedBookId) {
        Page page = pageRepository.findByIdForUpdate(pageId).orElseThrow(PageAccess::pageNotFound);
        if (page.getBookId() != lockedBookId) {
            throw new BusinessException(ErrorCode.INVALID_STATE);
        }
        return page;
    }

    /** 보기: 페이지를 찾고 볼 수 있는지 확인 */
    public Page findPageForViewer(AuthUser user, long pageId) {
        Page page = pageRepository.findById(pageId).orElseThrow(PageAccess::pageNotFound);
        bookAccess.findForViewer(user, page.getBookId(), ErrorCode.PAGE_NOT_FOUND);
        return page;
    }

    private static BusinessException pageNotFound() {
        return new BusinessException(ErrorCode.PAGE_NOT_FOUND);
    }

    /** 사진 이동: 잠근 원래 책·받을 책·페이지 */
    public record MovingPage(Book source, Book target, Page page) {
    }

    /** 잠근 프로젝트·책·페이지 */
    public record LockedPage(Project project, Book book, Page page) {
    }
}
