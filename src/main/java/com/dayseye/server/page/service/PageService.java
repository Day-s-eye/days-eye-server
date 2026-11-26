package com.dayseye.server.page.service;

import com.dayseye.server.book.domain.Book;
import com.dayseye.server.book.dto.PageCounts;
import com.dayseye.server.book.dto.Progress;
import com.dayseye.server.book.service.BookAccess;
import com.dayseye.server.common.error.ConflictWithLatestException;
import com.dayseye.server.common.error.ErrorCode;
import com.dayseye.server.common.security.AuthUser;
import com.dayseye.server.common.storage.ImageFile;
import com.dayseye.server.common.storage.StorageService;
import com.dayseye.server.common.util.DbTime;
import com.dayseye.server.common.util.UtcTime;
import com.dayseye.server.job.domain.JobStatus;
import com.dayseye.server.job.domain.JobType;
import com.dayseye.server.job.service.JobService;
import com.dayseye.server.page.domain.CaptureMode;
import com.dayseye.server.page.domain.Page;
import com.dayseye.server.page.domain.PageImage;
import com.dayseye.server.page.domain.PageStatus;
import com.dayseye.server.page.dto.PageDetail;
import com.dayseye.server.page.dto.PageJob;
import com.dayseye.server.page.dto.PageList;
import com.dayseye.server.page.dto.PageSummary;
import com.dayseye.server.page.dto.SeqLatest;
import com.dayseye.server.page.repository.PageCountRepository;
import com.dayseye.server.page.repository.PageImageRepository;
import com.dayseye.server.page.repository.PageRepository;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Collection;
import java.util.EnumSet;
import java.util.List;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * 페이지: 사진 업로드(페이지 생성), 목록, 상세, 재촬영.
 * - 업로드·재촬영: 사진을 S3에 저장하고, 한 트랜잭션으로 페이지·사진 행과 OCR 작업을 저장한다.
 *   DB 저장이 실패하면 올린 파일은 지운다 (롤백 후 정리, 실패해도 서비스에는 영향 없음)
 * - 바꾸는 API는 프로젝트 행 → 책 행 → 페이지 행 → 작업 순서로 잠근다
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PageService {

    /**
     * 폴링(updatedSince)은 이만큼 겹쳐서 돌려준다. 저장 시각(updated_at)보다 커밋이 늦게 끝난 변경
     * (예: 사진 업로드 중 S3 저장 시간)을 놓치지 않으려는 것. 같은 페이지가 두 번 오면 앱·웹은 id로 덮어쓴다
     */
    static final Duration POLL_OVERLAP = Duration.ofSeconds(10);

    private static final PageJob OCR_PENDING = new PageJob(JobType.OCR, JobStatus.PENDING, null);

    private final PageAccess access;
    private final BookAccess bookAccess;
    private final PageViews views;
    private final PageRepository pageRepository;
    private final PageImageRepository pageImageRepository;
    private final PageCountRepository pageCountRepository;
    private final JobService jobService;
    private final StorageService storage;
    private final DbTime dbTime;
    private final Clock clock;

    /**
     * 업로드: 주인만, 촬영 단계(CAPTURING)에서만. 같은 순번이 있으면 409 SEQ_DUPLICATE + 이미 있는 페이지 정보.
     * 책 행을 잠근 채로 순번을 확인하므로 같은 책의 동시 업로드끼리 순번이 겹치지 않는다.
     */
    @Transactional
    public PageSummary upload(AuthUser user, long bookId, int seq, CaptureMode captureMode, ImageFile image) {
        byte[] thumb = Thumbnails.jpeg(image.bytes());
        Book book = bookAccess.lockForOwner(user, bookId).book();
        BookAccess.requireCapturing(book);
        pageRepository.findByBookIdAndSeq(bookId, seq).ifPresent(existing -> {
            throw seqDuplicate(existing);
        });

        LocalDateTime now = UtcTime.now(clock);
        Page page = pageRepository.saveAndFlush(Page.uploaded(bookId, seq, now));
        PageImage saved = storeImage(page, 1, captureMode, image, thumb, user.userId(), now);
        page.attachFirstImage(saved.getId());
        jobService.enqueueOcr(bookId, page.getId(), saved.getId(), saved.getImageKey(), saved.getVersion(), now);
        log.info("페이지 업로드 bookId={} pageId={} seq={}", bookId, page.getId(), seq);
        return views.summary(page, saved, OCR_PENDING);
    }

    /**
     * 재촬영: 주인만, 촬영 단계에서만, 페이지 상태와 관계없이. 한 트랜잭션으로
     * 진행 중 작업 취소 → 사진 v(n+1) 추가 → 현재 사진 교체 → UPLOADED·판정 초기화 → OCR 등록. 순번은 그대로.
     */
    @Transactional
    public PageSummary replaceImage(AuthUser user, long pageId, CaptureMode captureMode, ImageFile image) {
        byte[] thumb = Thumbnails.jpeg(image.bytes());
        PageAccess.LockedPage locked = access.lockPageForOwner(user, pageId);
        BookAccess.requireCapturing(locked.book());
        Page page = locked.page();

        LocalDateTime now = UtcTime.now(clock);
        int canceled = jobService.cancelActiveJobsOfPage(page.getId(), now);
        int version = pageImageRepository.maxVersion(page.getId()) + 1;
        PageImage saved = storeImage(page, version, captureMode, image, thumb, user.userId(), now);
        page.replaceImage(saved.getId(), now);
        jobService.enqueueOcr(page.getBookId(), page.getId(), saved.getId(), saved.getImageKey(), version, now);
        log.info("재촬영 pageId={} 사진 버전={} 취소한 작업={}", page.getId(), version, canceled);
        return views.summary(page, saved, OCR_PENDING);
    }

    /**
     * 목록: 순번 순으로 전부. statuses가 비어 있으면 전체, updatedSince가 있으면 그 이후 바뀐 페이지만 (몇 초 겹쳐서).
     * 진행률은 항상 책 전체 기준. serverTime은 조회 전에 읽은 DB 시각 (다음 폴링의 updatedSince)
     */
    @Transactional(readOnly = true)
    public PageList list(AuthUser user, long bookId, Collection<PageStatus> statuses, OffsetDateTime updatedSince) {
        bookAccess.findForViewer(user, bookId);
        LocalDateTime serverNow = dbTime.nowUtc();
        LocalDateTime since = updatedSince == null ? null
                : updatedSince.withOffsetSameInstant(ZoneOffset.UTC).toLocalDateTime().minus(POLL_OVERLAP);
        Collection<PageStatus> filter = statuses == null || statuses.isEmpty() ? EnumSet.allOf(PageStatus.class) : statuses;

        List<Page> pages = pageRepository.search(bookId, filter, since);
        Progress progress = PageCounts.of(pageCountRepository.countByStatus(List.of(bookId)).get(bookId)).progress();
        return new PageList(views.summaries(bookId, pages), progress, UtcTime.toSeoul(serverNow));
    }

    /** 상세: 항상 현재 사진 기준의 최신 결과 */
    @Transactional(readOnly = true)
    public PageDetail get(AuthUser user, long pageId) {
        return views.detail(access.findPageForViewer(user, pageId));
    }

    /** 원본·썸네일을 S3에 올리고 사진 행을 만든다. 이 트랜잭션이 롤백되면 올린 파일을 지운다 */
    private PageImage storeImage(Page page, int version, CaptureMode captureMode, ImageFile image, byte[] thumb,
                                 long uploaderId, LocalDateTime now) {
        String originalKey = PageKeys.original(page.getBookId(), page.getId(), version, image.extension());
        String thumbKey = PageKeys.thumb(page.getBookId(), page.getId(), version);
        deleteOnRollback(List.of(originalKey, thumbKey));
        storage.put(originalKey, image.bytes(), image.contentType());
        storage.put(thumbKey, thumb, "image/jpeg");
        return pageImageRepository.saveAndFlush(
                PageImage.of(page.getId(), version, originalKey, thumbKey, captureMode, uploaderId, now));
    }

    private ConflictWithLatestException seqDuplicate(Page existing) {
        PageImage image = pageImageRepository.findById(existing.getCurrentImageId()).orElseThrow();
        SeqLatest latest = new SeqLatest(existing.getId(), existing.getSeq(), image.getVersion(),
                UtcTime.toSeoul(image.getCreatedAt()));
        return ConflictWithLatestException.of(ErrorCode.SEQ_DUPLICATE, "seq", "중복", latest);
    }

    private void deleteOnRollback(List<String> keys) {
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCompletion(int status) {
                if (status == STATUS_COMMITTED) {
                    return;
                }
                for (String key : keys) {
                    try {
                        storage.delete(key);
                    } catch (RuntimeException e) {
                        log.warn("저장하지 못한 업로드 파일을 지우지 못했습니다 key={}", key, e);
                    }
                }
            }
        });
    }
}
