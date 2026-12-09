package com.dayseye.server.production.service;

import com.dayseye.server.book.domain.Book;
import com.dayseye.server.book.domain.BookStatus;
import com.dayseye.server.book.service.BookAccess;
import com.dayseye.server.common.error.BusinessException;
import com.dayseye.server.common.error.ConflictWithLatestException;
import com.dayseye.server.common.error.ErrorCode;
import com.dayseye.server.common.security.AuthUser;
import com.dayseye.server.common.util.UtcTime;
import com.dayseye.server.page.domain.Page;
import com.dayseye.server.page.repository.PageRepository;
import com.dayseye.server.page.service.PageAccess;
import com.dayseye.server.production.domain.MetadataVersion;
import com.dayseye.server.production.domain.PageStructureReview;
import com.dayseye.server.production.dto.BlockType;
import com.dayseye.server.production.dto.MetadataBlock;
import com.dayseye.server.production.dto.MetadataLatest;
import com.dayseye.server.production.dto.StructureReview;
import com.dayseye.server.production.dto.StructureReviewList;
import com.dayseye.server.production.repository.MetadataVersionRepository;
import com.dayseye.server.production.repository.PageStructureReviewRepository;
import com.dayseye.server.user.domain.User;
import com.dayseye.server.user.dto.UserRef;
import com.dayseye.server.user.repository.UserRepository;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 쪽별 구조 확인 (2026-12-09). 구조 검수(METADATA_REVIEW)에서 사람이 쪽마다 "구조를 확인했다"고 표시한다.
 * 구조 데이터는 책 전체가 한 문서라서 쪽은 page_mark로 나눈다: n번째 page_mark부터 다음 page_mark 앞까지가 n번째 페이지(순번 순).
 * 첫 page_mark 앞의 블록(표지 구역 등)은 첫 페이지로, 페이지 수보다 많은 page_mark 뒤의 블록은 마지막 페이지로 친다 (웹과 같은 규칙).
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class StructureReviewService {

    private final PageAccess pageAccess;
    private final BookAccess bookAccess;
    private final PageRepository pageRepository;
    private final MetadataVersionRepository metadataVersionRepository;
    private final PageStructureReviewRepository reviewRepository;
    private final UserRepository userRepository;
    private final Clock clock;

    /**
     * 확인·확인 해제: 주인만, 책이 METADATA_REVIEW일 때만 (아니면 409 INVALID_STATE).
     * metadataVersion이 최신 구조 버전이 아니면 409 VERSION_CONFLICT + 최신 버전 정보 (다른 곳에서 고친 구조를 보지 않고 확인하는 일 방지).
     */
    @Transactional
    public StructureReview review(AuthUser user, long pageId, boolean checked, int metadataVersion) {
        PageAccess.LockedPage locked = pageAccess.lockPageForOwner(user, pageId);
        BookAccess.requireStatus(locked.book(), BookStatus.METADATA_REVIEW);
        MetadataVersion latest = metadataVersionRepository.findFirstByBookIdOrderByVersionDesc(locked.book().getId())
                .orElseThrow(() -> new BusinessException(ErrorCode.METADATA_NOT_READY));
        if (latest.getVersion() != metadataVersion) {
            throw ConflictWithLatestException.of(ErrorCode.VERSION_CONFLICT, "metadataVersion",
                    "최신 버전은 " + latest.getVersion() + "입니다",
                    new MetadataLatest(latest.getVersion(), latest.getSource(), UtcTime.toSeoul(latest.getCreatedAt())));
        }
        Page page = locked.page();
        if (!checked) {
            reviewRepository.deleteByPageIds(List.of(pageId));
            return StructureReview.unchecked(pageId, page.getSeq());
        }
        LocalDateTime now = UtcTime.now(clock);
        PageStructureReview review = reviewRepository.findById(pageId)
                .map(r -> {
                    r.recheck(metadataVersion, user.userId(), now);
                    return r;
                })
                .orElseGet(() -> reviewRepository.save(PageStructureReview.of(pageId, metadataVersion, user.userId(), now)));
        return view(page, review, userRefs(Set.of(user.userId())));
    }

    /** 책 전체 쪽의 구조 확인 (순번 순): 주인·관리자, 단계와 관계없이 */
    @Transactional(readOnly = true)
    public StructureReviewList list(AuthUser user, long bookId) {
        Book book = bookAccess.findForViewer(user, bookId).book();
        List<Page> pages = pageRepository.findByBookIdOrderBySeqAsc(book.getId());
        Map<Long, PageStructureReview> reviews = reviewRepository.findByPageIdIn(pages.stream().map(Page::getId).toList())
                .stream().collect(Collectors.toMap(PageStructureReview::getPageId, Function.identity()));
        Map<Long, UserRef> users = userRefs(reviews.values().stream().map(PageStructureReview::getCheckedBy)
                .collect(Collectors.toSet()));
        return new StructureReviewList(pages.stream().map(p -> view(p, reviews.get(p.getId()), users)).toList());
    }

    /**
     * 구조를 저장할 때 (MetadataService.update, 책 행을 잠근 상태): 블록이 실제로 바뀐 쪽만 확인을 푼다.
     * 확인 필요 표시(needsCheck)만 바뀐 것은 바뀐 것으로 보지 않는다.
     *
     * @return 확인을 푼 쪽 수
     */
    public int clearChangedPages(long bookId, List<MetadataBlock> before, List<MetadataBlock> after) {
        List<Page> pages = pageRepository.findByBookIdOrderBySeqAsc(bookId);
        List<Long> changed = changedPages(before, after, pages.size()).stream().map(i -> pages.get(i).getId()).toList();
        if (changed.isEmpty()) {
            return 0;
        }
        int cleared = reviewRepository.deleteByPageIds(changed);
        if (cleared > 0) {
            log.info("구조가 바뀐 쪽의 구조 확인을 풂 bookId={} 바뀐 쪽 {}개 중 확인 해제 {}개", bookId, changed.size(), cleared);
        }
        return cleared;
    }

    /** 블록이 바뀐 페이지의 차례 (0부터) */
    static Set<Integer> changedPages(List<MetadataBlock> before, List<MetadataBlock> after, int pageCount) {
        Set<Integer> changed = new TreeSet<>();
        if (pageCount == 0) {
            return changed;
        }
        List<List<MetadataBlock>> a = byPage(before, pageCount);
        List<List<MetadataBlock>> b = byPage(after, pageCount);
        for (int i = 0; i < pageCount; i++) {
            if (!sameBlocks(a.get(i), b.get(i))) {
                changed.add(i);
            }
        }
        return changed;
    }

    static List<List<MetadataBlock>> byPage(List<MetadataBlock> blocks, int pageCount) {
        List<List<MetadataBlock>> pages = new ArrayList<>();
        for (int i = 0; i < pageCount; i++) {
            pages.add(new ArrayList<>());
        }
        int marks = 0;
        for (MetadataBlock block : blocks) {
            if (block.type() == BlockType.PAGE_MARK) {
                marks++;
            }
            pages.get(Math.min(Math.max(marks - 1, 0), pageCount - 1)).add(block);
        }
        return pages;
    }

    private static boolean sameBlocks(List<MetadataBlock> a, List<MetadataBlock> b) {
        if (a.size() != b.size()) {
            return false;
        }
        for (int i = 0; i < a.size(); i++) {
            if (!a.get(i).sameStructure(b.get(i))) {
                return false;
            }
        }
        return true;
    }

    private static StructureReview view(Page page, PageStructureReview review, Map<Long, UserRef> users) {
        if (review == null) {
            return StructureReview.unchecked(page.getId(), page.getSeq());
        }
        return new StructureReview(page.getId(), page.getSeq(), true, users.get(review.getCheckedBy()),
                UtcTime.toSeoul(review.getCheckedAt()), review.getMetadataVersion());
    }

    private Map<Long, UserRef> userRefs(Set<Long> ids) {
        if (ids.isEmpty()) {
            return Map.of();
        }
        return userRepository.findAllById(ids).stream()
                .collect(Collectors.toMap(User::getId, u -> new UserRef(u.getId(), u.getName())));
    }
}
