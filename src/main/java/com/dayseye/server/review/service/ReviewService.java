package com.dayseye.server.review.service;

import com.dayseye.server.book.service.BookAccess;
import com.dayseye.server.common.error.BusinessException;
import com.dayseye.server.common.error.ConflictWithLatestException;
import com.dayseye.server.common.error.ErrorCode;
import com.dayseye.server.common.security.AuthUser;
import com.dayseye.server.common.storage.StorageService;
import com.dayseye.server.common.util.UtcTime;
import com.dayseye.server.page.domain.Page;
import com.dayseye.server.page.domain.PageText;
import com.dayseye.server.page.domain.ReviewResult;
import com.dayseye.server.page.repository.PageCountRepository;
import com.dayseye.server.page.repository.PageRepository;
import com.dayseye.server.page.repository.PageTextRepository;
import com.dayseye.server.page.service.PageAccess;
import com.dayseye.server.page.service.PageKeys;
import com.dayseye.server.page.service.PageViews;
import com.dayseye.server.book.dto.PageCounts;
import com.dayseye.server.book.dto.Progress;
import com.dayseye.server.review.dto.ReviewResponse;
import com.dayseye.server.review.dto.TextCorrectionResponse;
import com.dayseye.server.review.dto.TextVersionList;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * 검수: O/X 판정, 텍스트 정정(새 버전), 텍스트 버전 이력.
 * 판정·정정은 주인만, 촬영·검수 단계(CAPTURING)에서만. 프로젝트 행 → 페이지 행 순서로 잠근다.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ReviewService {

    private static final String MARKDOWN = "text/markdown; charset=utf-8";

    private final PageAccess access;
    private final PageViews views;
    private final PageRepository pageRepository;
    private final PageTextRepository pageTextRepository;
    private final PageCountRepository pageCountRepository;
    private final StorageService storage;
    private final Clock clock;

    /**
     * 판정: PROOF_DONE(검수 대기)·VERIFIED(판정 변경)·RETAKE_REQUESTED(재촬영 요청 되돌리기)일 때만, 그 외는 409 REVIEW_NOT_READY.
     * O → VERIFIED, X_PHOTO → RETAKE_REQUESTED, X_TEXT → CORRECTION_PENDING. 응답에 갱신된 진행률
     */
    @Transactional
    public ReviewResponse review(AuthUser user, long pageId, ReviewResult result) {
        PageAccess.LockedPage locked = access.lockPageForOwner(user, pageId);
        BookAccess.requireCapturing(locked.book());
        Page page = locked.page();
        if (!page.getStatus().isReviewable()) {
            throw new BusinessException(ErrorCode.REVIEW_NOT_READY);
        }
        page.review(result, user.userId(), UtcTime.now(clock));
        pageRepository.flush(); // 진행률은 SQL로 세므로 바뀐 상태를 먼저 반영
        Progress progress = PageCounts.of(pageCountRepository.countByStatus(List.of(page.getBookId()))
                .get(page.getBookId())).progress();
        return new ReviewResponse(views.summary(page), progress);
    }

    /**
     * 정정: PROOF_DONE·CORRECTION_PENDING일 때만 (VERIFIED는 먼저 판정을 바꿔야 함, 409 INVALID_STATE).
     * baseVersion이 현재 사진 기준 최신 버전이 아니면 409 VERSION_CONFLICT + 최신 텍스트.
     * 덮어쓰지 않고 HUMAN 버전을 새로 추가하고, 정정 대기였으면 다시 검수 대기(PROOF_DONE)로.
     */
    @Transactional
    public TextCorrectionResponse correct(AuthUser user, long pageId, int baseVersion, String content) {
        PageAccess.LockedPage locked = access.lockPageForOwner(user, pageId);
        BookAccess.requireCapturing(locked.book());
        Page page = locked.page();
        if (!page.getStatus().isCorrectable()) {
            throw new BusinessException(ErrorCode.INVALID_STATE);
        }
        PageText latest = pageTextRepository.findFirstByPageIdAndImageIdOrderByVersionDesc(page.getId(), page.getCurrentImageId())
                .orElseThrow(() -> new BusinessException(ErrorCode.INVALID_STATE));
        if (latest.getVersion() != baseVersion) {
            throw ConflictWithLatestException.of(ErrorCode.VERSION_CONFLICT, "baseVersion",
                    "최신 버전은 " + latest.getVersion() + "입니다", views.text(latest));
        }

        LocalDateTime now = UtcTime.now(clock);
        int version = pageTextRepository.maxVersion(page.getId()) + 1;
        String key = PageKeys.textMd(page.getBookId(), page.getId(), version);
        deleteOnRollback(key);
        storage.putText(key, content, MARKDOWN);
        PageText saved = pageTextRepository.saveAndFlush(
                PageText.human(page.getId(), version, page.getCurrentImageId(), baseVersion, key, user.userId(), now));
        page.textCorrected(now);
        log.info("텍스트 정정 pageId={} 버전 {} → {}", page.getId(), baseVersion, version);
        return new TextCorrectionResponse(views.text(saved), page.getStatus());
    }

    /** 이력: 최신 버전부터. 기본은 현재 사진의 버전만, allImages면 재촬영 전 사진의 텍스트까지 */
    @Transactional(readOnly = true)
    public TextVersionList texts(AuthUser user, long pageId, boolean allImages) {
        Page page = access.findPageForViewer(user, pageId);
        List<PageText> texts = allImages
                ? pageTextRepository.findAllByPageIdOrderByVersionDesc(page.getId())
                : pageTextRepository.findAllByPageIdAndImageIdOrderByVersionDesc(page.getId(), page.getCurrentImageId());
        return new TextVersionList(views.texts(texts));
    }

    private void deleteOnRollback(String key) {
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCompletion(int status) {
                if (status != STATUS_COMMITTED) {
                    try {
                        storage.delete(key);
                    } catch (RuntimeException e) {
                        log.warn("저장하지 못한 텍스트 파일을 지우지 못했습니다 key={}", key, e);
                    }
                }
            }
        });
    }
}
