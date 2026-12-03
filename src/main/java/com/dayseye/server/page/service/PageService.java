package com.dayseye.server.page.service;

import com.dayseye.server.book.domain.Book;
import com.dayseye.server.book.dto.PageCounts;
import com.dayseye.server.book.dto.Progress;
import com.dayseye.server.book.service.BookAccess;
import com.dayseye.server.common.error.BusinessException;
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
import com.dayseye.server.page.repository.PageDeletionRepository;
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
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * 페이지: 사진 업로드(페이지 생성), 목록, 상세, 재촬영, 사진 이동·삭제.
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
    private final PageDeletionRepository pageDeletionRepository;
    private final JobService jobService;
    private final StorageService storage;
    private final DbTime dbTime;
    private final Clock clock;

    /**
     * 업로드: 주인만, 촬영 단계(CAPTURING)에서만. 같은 순번이 있으면 409 SEQ_DUPLICATE + 이미 있는 페이지 정보.
     * 책 행을 잠근 채로 순번을 확인하므로 같은 책의 동시 업로드끼리 순번이 겹치지 않는다.
     * clientRef(선택)를 같은 사람이 이미 쓴 적이 있으면 새로 저장하지 않고 그 페이지를 돌려준다 (created=false, 응답 200).
     * 이때는 순번·단계 검사를 하지 않는다 (응답을 못 받은 재전송이므로 처음 요청의 결과를 그대로)
     */
    @Transactional
    public UploadResult upload(AuthUser user, long bookId, int seq, CaptureMode captureMode, String clientRef, ImageFile image) {
        byte[] thumb = Thumbnails.jpeg(image.bytes());
        Book book = bookAccess.lockForOwner(user, bookId).book();
        if (clientRef != null) {
            var saved = pageImageRepository.findByUploadedByAndClientRef(user.userId(), clientRef);
            if (saved.isPresent()) {
                Page page = pageRepository.findById(saved.get().getPageId()).orElseThrow();
                if (page.getBookId() != bookId) {
                    throw BusinessException.withField(ErrorCode.INVALID_STATE, "clientRef", "다른 책의 사진입니다");
                }
                log.info("같은 clientRef 재전송 bookId={} pageId={}", bookId, page.getId());
                return new UploadResult(views.summary(page), false);
            }
        }
        BookAccess.requireCapturing(book);
        pageRepository.findByBookIdAndSeq(bookId, seq).ifPresent(existing -> {
            throw seqDuplicate(existing);
        });

        LocalDateTime now = UtcTime.now(clock);
        Page page = pageRepository.saveAndFlush(Page.uploaded(bookId, seq, now));
        PageImage saved = storeImage(page, 1, captureMode, clientRef, image, thumb, user.userId(), now);
        page.attachFirstImage(saved.getId());
        jobService.enqueueOcr(bookId, page.getId(), saved.getId(), saved.getImageKey(), saved.getVersion(), now);
        log.info("페이지 업로드 bookId={} pageId={} seq={}", bookId, page.getId(), seq);
        return new UploadResult(views.summary(page, saved, OCR_PENDING), true);
    }

    /** 업로드 결과. created=false면 같은 clientRef로 이미 저장된 페이지 (응답 200) */
    public record UploadResult(PageSummary page, boolean created) {
    }

    /**
     * 재촬영: 주인만, 촬영 단계에서만, 페이지 상태와 관계없이. 한 트랜잭션으로
     * 진행 중 작업 취소 → 사진 v(n+1) 추가 → 현재 사진 교체 → UPLOADED·판정 초기화 → OCR 등록. 순번은 그대로.
     * clientRef(선택)를 같은 사람이 이미 쓴 적이 있으면 새 버전을 만들지 않고 지금 페이지를 돌려준다 (단계 검사도 하지 않음)
     */
    @Transactional
    public PageSummary replaceImage(AuthUser user, long pageId, CaptureMode captureMode, String clientRef, ImageFile image) {
        byte[] thumb = Thumbnails.jpeg(image.bytes());
        PageAccess.LockedPage locked = access.lockPageForOwner(user, pageId);
        Page page = locked.page();
        if (clientRef != null) {
            var saved = pageImageRepository.findByUploadedByAndClientRef(user.userId(), clientRef);
            if (saved.isPresent()) {
                if (saved.get().getPageId() != pageId) {
                    throw BusinessException.withField(ErrorCode.INVALID_STATE, "clientRef", "다른 페이지의 사진입니다");
                }
                log.info("같은 clientRef 재촬영 재전송 pageId={}", pageId);
                return views.summary(page);
            }
        }
        BookAccess.requireCapturing(locked.book());

        LocalDateTime now = UtcTime.now(clock);
        int canceled = jobService.cancelActiveJobsOfPage(page.getId(), now);
        int version = pageImageRepository.maxVersion(page.getId()) + 1;
        PageImage saved = storeImage(page, version, captureMode, clientRef, image, thumb, user.userId(), now);
        page.replaceImage(saved.getId(), now);
        jobService.enqueueOcr(page.getBookId(), page.getId(), saved.getId(), saved.getImageKey(), version, now);
        log.info("재촬영 pageId={} 사진 버전={} 취소한 작업={}", page.getId(), version, canceled);
        return views.summary(page, saved, OCR_PENDING);
    }

    /**
     * 사진 이동: 주인만, 두 책 모두 촬영 단계에서만. 한 트랜잭션으로
     * 받을 책 맨 뒤 순번으로 옮김 → 원래 책의 뒤 순번 당김 → 작업 기록을 받을 책으로 (대기·진행 중 작업은 취소 후 다시 등록).
     * 상태·판정·사진·텍스트는 그대로, S3 파일은 옮기지 않는다 (DB에 저장된 키 그대로)
     */
    @Transactional
    public PageSummary move(AuthUser user, long pageId, long targetBookId) {
        PageAccess.MovingPage locked = access.lockForMove(user, pageId, targetBookId);
        BookAccess.requireCapturing(locked.source());
        BookAccess.requireCapturing(locked.target());
        Page page = locked.page();
        long sourceBookId = page.getBookId();
        int oldSeq = page.getSeq();

        LocalDateTime now = UtcTime.now(clock);
        int newSeq = pageRepository.maxSeq(targetBookId) + 1;
        page.moveTo(targetBookId, newSeq, now);
        int shifted = pageRepository.shiftSeqsAfter(sourceBookId, oldSeq, now);
        int requeued = jobService.moveJobsOfPage(pageId, targetBookId, now);
        log.info("사진 이동 pageId={} bookId {}→{} seq {}→{} 당긴 페이지={} 다시 등록한 작업={}",
                pageId, sourceBookId, targetBookId, oldSeq, newSeq, shifted, requeued);
        return views.summary(page);
    }

    /**
     * 사진 삭제: 주인만, 촬영 단계에서만, 페이지 상태와 관계없이. 한 트랜잭션으로
     * 텍스트·작업·사진·페이지를 실제로 지우고 뒤 순번을 당긴다. S3 파일은 커밋 뒤에 지운다
     */
    @Transactional
    public void delete(AuthUser user, long pageId) {
        PageAccess.LockedPage locked = access.lockPageForOwner(user, pageId);
        BookAccess.requireCapturing(locked.book());
        Page page = locked.page();
        long bookId = page.getBookId();
        int seq = page.getSeq();

        List<Long> jobIds = jobService.lockAllJobsOfPage(pageId);
        List<String> keys = pageDeletionRepository.findImageKeys(pageId);
        pageDeletionRepository.deleteTexts(pageId);
        jobService.deleteJobsOfPage(jobIds);
        pageDeletionRepository.deleteImagesAndPage(pageId);
        int shifted = pageRepository.shiftSeqsAfter(bookId, seq, UtcTime.now(clock));
        deleteAfterCommit(keys);
        log.info("사진 삭제 bookId={} pageId={} seq={} 지운 작업={} 당긴 페이지={}", bookId, pageId, seq, jobIds.size(), shifted);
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
    private PageImage storeImage(Page page, int version, CaptureMode captureMode, String clientRef, ImageFile image, byte[] thumb,
                                 long uploaderId, LocalDateTime now) {
        String originalKey = PageKeys.original(page.getBookId(), page.getId(), version, image.extension());
        String thumbKey = PageKeys.thumb(page.getBookId(), page.getId(), version);
        deleteOnRollback(List.of(originalKey, thumbKey));
        storage.put(originalKey, image.bytes(), image.contentType());
        storage.put(thumbKey, thumb, "image/jpeg");
        try {
            return pageImageRepository.saveAndFlush(
                    PageImage.of(page.getId(), version, originalKey, thumbKey, captureMode, clientRef, uploaderId, now));
        } catch (DataIntegrityViolationException e) {
            if (clientRef == null) {
                throw e;
            }
            // 같은 clientRef를 다른 책·페이지에 동시에 보낸 경우 (같은 책·페이지끼리는 행 잠금으로 순서가 정해짐)
            throw BusinessException.withField(ErrorCode.INVALID_STATE, "clientRef", "이미 다른 사진에 쓴 값입니다");
        }
    }

    private ConflictWithLatestException seqDuplicate(Page existing) {
        PageImage image = pageImageRepository.findById(existing.getCurrentImageId()).orElseThrow();
        SeqLatest latest = new SeqLatest(existing.getId(), existing.getSeq(), image.getVersion(),
                UtcTime.toSeoul(image.getCreatedAt()), image.getClientRef());
        return ConflictWithLatestException.of(ErrorCode.SEQ_DUPLICATE, "seq", "중복", latest);
    }

    /** 커밋된 뒤 S3 파일을 지운다. 실패해도 응답에는 영향 없음 (DB에는 이미 키가 없음) */
    private void deleteAfterCommit(List<String> keys) {
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                for (String key : keys) {
                    try {
                        storage.delete(key);
                    } catch (RuntimeException e) {
                        log.warn("지운 사진의 파일을 S3에서 지우지 못했습니다 key={}", key, e);
                    }
                }
            }
        });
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
