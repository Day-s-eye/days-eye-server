package com.dayseye.server.book.domain;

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
 * books: 프로젝트 안의 책 한 권. 촬영·검수·메타데이터·변환·최종 승인은 책마다 진행한다.
 * - 상태(status)는 정해진 순서로만 바뀐다 (CLAUDE.md "상태 전이"). 이 엔티티로 바꾸는 것은 단계 API와 복구 스케줄러뿐이고,
 *   METADATA_REVIEW·FINAL_REVIEW로 넘기는 것은 워커가 DB에서 직접 한다
 * - 주인은 프로젝트 주인 (projects.owner_id). 책에는 따로 두지 않는다
 * - 삭제는 deleted_at 기록 (삭제 표시). 프로젝트가 삭제돼도 없는 것으로 취급
 * - 진행률은 저장하지 않고 pages.status 집계로 계산
 * - 바뀐 컬럼만 UPDATE (@DynamicUpdate): 워커가 바꾸는 status 등을 덮어쓰지 않도록. 바꾸기 전에는 행을 FOR UPDATE로 잠근다
 * - created_at·updated_at은 응답에 바로 쓰려고 서버 시각으로 넣는다 (워커가 바꿀 때는 DB의 ON UPDATE가 갱신)
 */
@Entity
@Table(name = "books")
@Getter
@DynamicUpdate
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Book {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "project_id", nullable = false)
    private Long projectId;

    @Column(nullable = false, length = 255)
    private String title;

    @Column(length = 255)
    private String author;

    @Column(length = 255)
    private String publisher;

    @Column(length = 20)
    private String isbn;

    /** 출판 연도 (도서 검색 결과로 채우고 사람이 확인·수정) */
    @Column(name = "publish_year")
    private Integer publishYear;

    @Column(name = "cover_key", length = 512)
    private String coverKey;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(nullable = false, length = 30)
    private BookStatus status;

    @Column(name = "final_approved_by")
    private Long finalApprovedBy;

    @Column(name = "final_approved_at")
    private LocalDateTime finalApprovedAt;

    @Column(name = "deleted_at")
    private LocalDateTime deletedAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    /** 프로젝트 주인이 추가한다. 촬영 중(CAPTURING)으로 시작 */
    public static Book create(long projectId, String title, String author, String publisher, String isbn, Integer publishYear,
                              LocalDateTime nowUtc) {
        Book book = new Book();
        book.projectId = projectId;
        book.title = title;
        book.author = author;
        book.publisher = publisher;
        book.isbn = isbn;
        book.publishYear = publishYear;
        book.status = BookStatus.CAPTURING;
        book.createdAt = nowUtc;
        book.updatedAt = nowUtc;
        return book;
    }

    public boolean isCompleted() {
        return status == BookStatus.COMPLETED;
    }

    /**
     * 한 번이라도 최종 승인된 책 (지금 완료이거나, 완료 후 다시 열어 고치는 중). 도서관 자산이라 삭제는 관리자만,
     * 주인이 탈퇴해도 남긴다. 다시 열어도 final_approved_*는 마지막 승인 기록으로 남는다
     */
    public boolean hasBeenApproved() {
        return status == BookStatus.COMPLETED || finalApprovedAt != null;
    }

    public void changeTitle(String title, LocalDateTime nowUtc) {
        this.title = title;
        touch(nowUtc);
    }

    public void changeAuthor(String author, LocalDateTime nowUtc) {
        this.author = author;
        touch(nowUtc);
    }

    public void changePublisher(String publisher, LocalDateTime nowUtc) {
        this.publisher = publisher;
        touch(nowUtc);
    }

    public void changeIsbn(String isbn, LocalDateTime nowUtc) {
        this.isbn = isbn;
        touch(nowUtc);
    }

    public void changePublishYear(Integer publishYear, LocalDateTime nowUtc) {
        this.publishYear = publishYear;
        touch(nowUtc);
    }

    public void changeCover(String coverKey, LocalDateTime nowUtc) {
        this.coverKey = coverKey;
        touch(nowUtc);
    }

    /** 검증 완료: CAPTURING → METADATA_RUNNING (메타데이터 작업 등록과 같은 트랜잭션) */
    public void startMetadata(LocalDateTime nowUtc) {
        this.status = BookStatus.METADATA_RUNNING;
        touch(nowUtc);
    }

    /** 변환 요청: METADATA_REVIEW → CONVERTING (HWP_EXPORT 작업 등록과 같은 트랜잭션) */
    public void startConversion(LocalDateTime nowUtc) {
        this.status = BookStatus.CONVERTING;
        touch(nowUtc);
    }

    /** 최종 승인 (주인): FINAL_REVIEW → COMPLETED, 승인자·시각 기록 */
    public void approve(long approverId, LocalDateTime nowUtc) {
        this.status = BookStatus.COMPLETED;
        this.finalApprovedBy = approverId;
        this.finalApprovedAt = nowUtc;
        touch(nowUtc);
    }

    /** 완료 후 다시 열기 (주인): COMPLETED → METADATA_REVIEW. 마지막 승인 기록(final_approved_*)은 그대로 둔다 */
    public void reopen(LocalDateTime nowUtc) {
        this.status = BookStatus.METADATA_REVIEW;
        touch(nowUtc);
    }

    /** 표지 지우기 */
    public void removeCover(LocalDateTime nowUtc) {
        this.coverKey = null;
        touch(nowUtc);
    }

    /** 검수 화면으로 되돌리기 (주인): FINAL_REVIEW → METADATA_REVIEW */
    public void returnToReview(LocalDateTime nowUtc) {
        this.status = BookStatus.METADATA_REVIEW;
        touch(nowUtc);
    }

    /** 변환(HWP_EXPORT) 작업이 FAILED로 확정됨 (복구 스케줄러): 제작 담당자가 다시 변환을 요청할 수 있게 METADATA_REVIEW로 */
    public void conversionFailed(LocalDateTime nowUtc) {
        if (status == BookStatus.CONVERTING) {
            this.status = BookStatus.METADATA_REVIEW;
            touch(nowUtc);
        }
    }

    /** 다른 프로젝트로 옮김. 진행 상태와 페이지·작업·산출물은 책에 붙어 있어 그대로 */
    public void moveTo(long projectId, LocalDateTime nowUtc) {
        this.projectId = projectId;
        touch(nowUtc);
    }

    public void markDeleted(LocalDateTime nowUtc) {
        this.deletedAt = nowUtc;
        touch(nowUtc);
    }

    private void touch(LocalDateTime nowUtc) {
        this.updatedAt = nowUtc;
    }
}
