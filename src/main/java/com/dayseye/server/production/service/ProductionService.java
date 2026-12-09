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
import com.dayseye.server.page.domain.Page;
import com.dayseye.server.page.domain.PageStatus;
import com.dayseye.server.page.repository.PageRepository;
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
import com.dayseye.server.book.domain.Book;
import com.dayseye.server.book.domain.BookStatus;
import com.dayseye.server.book.dto.BookDetail;
import com.dayseye.server.book.dto.BookJob;
import com.dayseye.server.book.service.BookAccess;
import com.dayseye.server.book.service.BookService;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 제작 단계 API: 검증 완료(→ METADATA 작업), HWP 변환 요청(→ HWP_EXPORT 작업), 최종 승인·되돌리기, 내보내기.
 * 1차는 기관 담당자 한 명이 제작과 최종 승인을 모두 맡으므로 단계를 바꾸는 API는 전부 주인만 (2026-11-24).
 * 상태를 바꾸는 API는 프로젝트 → 책 행을 FOR UPDATE로 잠근 뒤 단계를 확인하고, 작업 등록까지 한 트랜잭션으로 한다.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ProductionService {

    /** 빈 순번 목록은 이 개수까지만 보여 준다 (순번에 상한이 없어 아주 큰 순번이 오면 목록이 끝없이 길어지므로) */
    static final int MAX_MISSING_SEQS = 1000;

    private final BookAccess access;
    private final PageRepository pageRepository;
    private final MetadataVersionRepository metadataVersionRepository;
    private final BookFileRepository bookFileRepository;
    private final ExportLogRepository exportLogRepository;
    private final JobService jobService;
    private final BookService bookService;
    private final StorageService storage;
    private final Clock clock;

    /**
     * 검증 완료: 주인만, CAPTURING에서만. 페이지 없음·O 판정 안 된 페이지·재촬영 대기·빈 순번이 하나라도 있으면
     * 409 PAGES_NOT_VERIFIED + 목록. 통과하면 METADATA_RUNNING + METADATA 작업 등록 (이때부터 페이지 텍스트는 고정).
     * 책 행을 잠근 채로 확인하므로 그사이 업로드·재촬영이 끼어들지 못한다.
     */
    @Transactional
    public JobAccepted completeVerification(AuthUser user, long bookId) {
        Book book = access.lockForOwner(user, bookId).book();
        BookAccess.requireCapturing(book);
        List<Page> pages = pageRepository.search(bookId, EnumSet.allOf(PageStatus.class), null);
        VerificationBlocking blocking = blockingOf(pages);
        if (blocking.isBlocked()) {
            throw new DetailedBusinessException(ErrorCode.PAGES_NOT_VERIFIED, List.of(), "blocking", blocking);
        }
        LocalDateTime now = UtcTime.now(clock);
        book.startMetadata(now);
        jobService.enqueue(JobType.METADATA, bookId, null, null, Map.of("pageCount", pages.size()), now);
        log.info("검증 완료 bookId={} 페이지 {}쪽, 메타데이터 작업 등록", bookId, pages.size());
        return new JobAccepted(book.getStatus(), new BookJob(JobType.METADATA, JobStatus.PENDING, null));
    }

    /**
     * HWP 변환 요청: 주인만, METADATA_REVIEW에서만, 메타데이터가 있어야 함(409 METADATA_NOT_READY).
     * CONVERTING + 최신 메타데이터 버전으로 HWP_EXPORT 작업 등록. 실패하면 스케줄러가 METADATA_REVIEW로 되돌리고 다시 요청할 수 있다.
     */
    @Transactional
    public JobAccepted buildBook(AuthUser user, long bookId) {
        Book book = access.lockForOwner(user, bookId).book();
        BookAccess.requireStatus(book, BookStatus.METADATA_REVIEW);
        MetadataVersion metadata = metadataVersionRepository.findFirstByBookIdOrderByVersionDesc(bookId)
                .orElseThrow(() -> new BusinessException(ErrorCode.METADATA_NOT_READY));
        LocalDateTime now = UtcTime.now(clock);
        book.startConversion(now);
        jobService.enqueue(JobType.HWP_EXPORT, bookId, null, null,
                Map.of("metadataVersionId", metadata.getId(), "metadataVersion", metadata.getVersion()), now);
        log.info("변환 요청 bookId={} 메타데이터 v{}", bookId, metadata.getVersion());
        return new JobAccepted(book.getStatus(), new BookJob(JobType.HWP_EXPORT, JobStatus.PENDING, null));
    }

    /**
     * 최종 승인: 주인만, FINAL_REVIEW에서만. 확인한 파일 버전이 최신이 아니면 409 BOOK_FILE_CHANGED
     * (미리보기로 확인하지 않은 파일을 승인하는 일 방지). 승인자·시각 기록 후 COMPLETED.
     */
    @Transactional
    public BookDetail approveBook(AuthUser user, long bookId, int bookFileVersion) {
        BookAccess.LockedBook locked = lockForFinalReview(user, bookId);
        BookFile latest = bookFileRepository.findFirstByBookIdOrderByVersionDesc(bookId)
                .orElseThrow(() -> new BusinessException(ErrorCode.BOOK_FILE_NOT_FOUND));
        if (latest.getVersion() != bookFileVersion) {
            throw BusinessException.withField(ErrorCode.BOOK_FILE_CHANGED, "bookFileVersion",
                    "최신 파일 버전은 " + latest.getVersion() + "입니다");
        }
        LocalDateTime now = UtcTime.now(clock);
        locked.book().approve(user.userId(), now);
        latest.approve(user.userId(), now);
        log.info("최종 승인 bookId={} 파일 v{} 승인자={}", bookId, latest.getVersion(), user.userId());
        return bookService.detail(locked.book(), locked.project());
    }

    /**
     * 되돌리기: 주인만, FINAL_REVIEW에서만. 최종 확인 중 고칠 곳을 발견하면 METADATA_REVIEW로 돌아가 DAISY 구조를 고친 뒤
     * 다시 변환을 요청한다. 같은 사람이 고치므로 사유를 받지 않고 메일도 보내지 않는다.
     */
    @Transactional
    public BookDetail returnToReview(AuthUser user, long bookId) {
        BookAccess.LockedBook locked = lockForFinalReview(user, bookId);
        locked.book().returnToReview(UtcTime.now(clock));
        log.info("검수 화면으로 되돌림 bookId={}", bookId);
        return bookService.detail(locked.book(), locked.project());
    }

    /**
     * 완료 후 다시 열기: 주인만, COMPLETED에서만. 최종 완료한 책에서 고칠 곳을 발견하면 METADATA_REVIEW로 돌아가 구조를 고치고
     * 다시 변환(build) → 최종 승인한다. 예전 완성 파일과 그 승인 기록(book_files.approved_*)은 그대로 남는다.
     * 이유는 기록용으로 서버 로그에 남긴다 (승인 해제와 같이 감사 테이블 없음). 메일 없음.
     */
    @Transactional
    public BookDetail reopenBook(AuthUser user, long bookId, String reason) {
        BookAccess.LockedBook locked = access.lockForOwner(user, bookId);
        BookAccess.requireStatus(locked.book(), BookStatus.COMPLETED);
        locked.book().reopen(UtcTime.now(clock));
        log.info("완료한 책 다시 열기 bookId={} 사용자={} 이유={}", bookId, user.userId(), reason);
        return bookService.detail(locked.book(), locked.project());
    }

    /**
     * 내보내기: 주인·관리자, 한 번이라도 최종 승인된 책만(409 NOT_COMPLETED). 마지막으로 승인한 완성 파일의 5분짜리 다운로드 URL을 주고
     * 다운로드 기록(export_logs)을 남긴다. 완료 후 다시 열어 고치는 중이거나 그동안 주인이 탈퇴해도 승인한 파일은 받을 수 있다
     * (새로 변환한 파일은 승인 전까지 주지 않음). 승인 기록이 없는 예전 완료 책은 최신 파일. 파일이 없으면 404 BOOK_FILE_NOT_FOUND.
     */
    @Transactional
    public ExportResponse exportBook(AuthUser user, long bookId) {
        Book book = access.findForViewer(user, bookId).book();
        if (!book.hasBeenApproved()) {
            throw new BusinessException(ErrorCode.NOT_COMPLETED);
        }
        BookFile file = bookFileRepository.findFirstByBookIdAndApprovedAtIsNotNullOrderByVersionDesc(bookId)
                .or(() -> book.isCompleted() ? bookFileRepository.findFirstByBookIdOrderByVersionDesc(bookId) : Optional.empty())
                .orElseThrow(() -> new BusinessException(ErrorCode.BOOK_FILE_NOT_FOUND));
        String fileName = safeFileName(book.getTitle()) + "." + extension(file.getFormat());
        PresignedUrl url = storage.presignDownload(file.getS3Key(), fileName);
        exportLogRepository.save(ExportLog.of(file.getId(), user.userId(), UtcTime.now(clock)));
        return new ExportResponse(url.url(), url.expiresAt(), fileName, file.getFormat(), file.getVersion());
    }

    private BookAccess.LockedBook lockForFinalReview(AuthUser user, long bookId) {
        BookAccess.LockedBook locked = access.lockForOwner(user, bookId);
        BookAccess.requireStatus(locked.book(), BookStatus.FINAL_REVIEW);
        return locked;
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
