package com.dayseye.server.page.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDateTime;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.DynamicUpdate;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * pages: 책의 한 쪽. 사진은 page_images, 텍스트는 page_texts에 버전으로 쌓는다.
 * - 상태는 정해진 순서로만 바뀐다 (CLAUDE.md "상태 전이"). API가 바꾸는 것은 업로드·재촬영·판정·정정뿐이고,
 *   OCR_DONE·PROOF_DONE은 워커가 DB에서 직접 바꾼다
 * - 바뀐 컬럼만 UPDATE (@DynamicUpdate): 워커가 바꾸는 status·detected_page_no를 덮어쓰지 않도록. 바꾸기 전에는 행을 FOR UPDATE로 잠근다
 * - updated_at은 웹 폴링(updatedSince)의 기준이라 서버가 바꿀 때마다 직접 넣는다 (워커가 바꿀 때는 DB의 ON UPDATE가 갱신)
 */
@Entity
@Table(name = "pages")
@Getter
@DynamicUpdate
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Page {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "book_id", nullable = false)
    private Long bookId;

    @Column(nullable = false)
    private int seq;

    @Column(name = "current_image_id")
    private Long currentImageId;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(nullable = false, length = 30)
    private PageStatus status;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "review_result", length = 30)
    private ReviewResult reviewResult;

    @Column(name = "reviewed_by")
    private Long reviewedBy;

    @Column(name = "reviewed_at")
    private LocalDateTime reviewedAt;

    @Column(name = "detected_page_no", length = 20)
    private String detectedPageNo;

    @Column(name = "proof_skipped", nullable = false)
    private boolean proofSkipped;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    /** 업로드: UPLOADED로 시작. 사진은 페이지 id가 생긴 뒤 attachFirstImage로 연결한다 (서로 참조하는 외래키) */
    public static Page uploaded(long bookId, int seq, LocalDateTime nowUtc) {
        Page page = new Page();
        page.bookId = bookId;
        page.seq = seq;
        page.status = PageStatus.UPLOADED;
        page.proofSkipped = false;
        page.createdAt = nowUtc;
        page.updatedAt = nowUtc;
        return page;
    }

    public void attachFirstImage(long imageId) {
        this.currentImageId = imageId;
    }

    /**
     * 재촬영: 어떤 상태에서든 새 사진으로 바꾸고 처음(UPLOADED)부터 다시. 판정·판정자·쪽번호·교열 건너뜀을 지운다.
     * 순번(seq)은 그대로. 진행 중 작업 취소와 OCR 재등록은 같은 트랜잭션에서 JobService가 한다
     */
    public void replaceImage(long imageId, LocalDateTime nowUtc) {
        this.currentImageId = imageId;
        this.status = PageStatus.UPLOADED;
        this.reviewResult = null;
        this.reviewedBy = null;
        this.reviewedAt = null;
        this.detectedPageNo = null;
        this.proofSkipped = false;
        this.updatedAt = nowUtc;
    }

    /**
     * 다른 책으로 옮김 (사진 이동): 받을 책의 맨 뒤 순번으로. 상태·판정·사진·텍스트는 그대로.
     * 원래 책의 순번 당기기와 작업 이동은 같은 트랜잭션에서 서비스가 한다
     */
    public void moveTo(long bookId, int seq, LocalDateTime nowUtc) {
        this.bookId = bookId;
        this.seq = seq;
        this.updatedAt = nowUtc;
    }

    /** O/X 판정. 판정할 수 있는 상태(PROOF_DONE, VERIFIED)인지는 서비스에서 먼저 확인한다 */
    public void review(ReviewResult result, long reviewerId, LocalDateTime nowUtc) {
        this.reviewResult = result;
        this.status = result.nextStatus();
        this.reviewedBy = reviewerId;
        this.reviewedAt = nowUtc;
        this.updatedAt = nowUtc;
    }

    /**
     * 교열 작업이 반복 실패해 FAILED로 확정됨 (복구 스케줄러): OCR 결과를 그대로 넘겨 검수 대기로 (proof_skipped=true, AI-005).
     * OCR_DONE일 때만 부른다
     */
    public void skipProofreading(LocalDateTime nowUtc) {
        this.status = PageStatus.PROOF_DONE;
        this.proofSkipped = true;
        this.updatedAt = nowUtc;
    }

    /** 상태는 그대로 두고 updated_at만 갱신 (작업 실패를 폴링하는 화면이 알 수 있게) */
    public void touch(LocalDateTime nowUtc) {
        this.updatedAt = nowUtc;
    }

    /** 사람이 텍스트를 고침: 정정 대기였으면 다시 검수 대기로 (PROOF_DONE에서 고치면 상태 그대로) */
    public void textCorrected(LocalDateTime nowUtc) {
        if (status == PageStatus.CORRECTION_PENDING) {
            this.status = PageStatus.PROOF_DONE;
        }
        this.updatedAt = nowUtc;
    }
}
