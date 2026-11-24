package com.dayseye.server.project.domain;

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
 * projects: 도서 한 권의 제작 프로젝트.
 * - 상태(status)는 정해진 순서로만 바뀐다 (CLAUDE.md "상태 전이"). 이 엔티티로 바꾸는 것은 단계 API와 복구 스케줄러뿐이고,
 *   METADATA_REVIEW·FINAL_REVIEW로 넘기는 것은 워커가 DB에서 직접 한다
 * - 삭제는 deleted_at 기록 (삭제 표시). 삭제된 프로젝트는 모든 API에서 없는 것으로 취급
 * - 진행률은 저장하지 않고 pages.status 집계로 계산
 * - 바뀐 컬럼만 UPDATE (@DynamicUpdate): 워커가 바꾸는 status 등을 덮어쓰지 않도록. 바꾸기 전에는 행을 FOR UPDATE로 잠근다
 * - created_at·updated_at은 응답에 바로 쓰려고 서버 시각으로 넣는다 (워커가 바꿀 때는 DB의 ON UPDATE가 갱신)
 */
@Entity
@Table(name = "projects")
@Getter
@DynamicUpdate
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Project {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "owner_id", nullable = false)
    private Long ownerId;

    @Column(nullable = false, length = 100)
    private String name;

    @Column(name = "book_title", nullable = false, length = 255)
    private String bookTitle;

    @Column(length = 255)
    private String author;

    @Column(length = 255)
    private String publisher;

    @Column(length = 20)
    private String isbn;

    @Column(name = "cover_key", length = 512)
    private String coverKey;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(nullable = false, length = 30)
    private ProjectStatus status;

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

    /** 제작 담당자가 만든다. 촬영 중(CAPTURING)으로 시작하고 만든 사람이 주인 */
    public static Project create(long ownerId, String name, String bookTitle, String author, String publisher,
                                 String isbn, LocalDateTime nowUtc) {
        Project project = new Project();
        project.ownerId = ownerId;
        project.name = name;
        project.bookTitle = bookTitle;
        project.author = author;
        project.publisher = publisher;
        project.isbn = isbn;
        project.status = ProjectStatus.CAPTURING;
        project.createdAt = nowUtc;
        project.updatedAt = nowUtc;
        return project;
    }

    public boolean isOwnedBy(long userId) {
        return ownerId == userId;
    }

    public boolean isCompleted() {
        return status == ProjectStatus.COMPLETED;
    }

    public void rename(String name, LocalDateTime nowUtc) {
        this.name = name;
        touch(nowUtc);
    }

    public void changeBookTitle(String bookTitle, LocalDateTime nowUtc) {
        this.bookTitle = bookTitle;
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

    public void changeCover(String coverKey, LocalDateTime nowUtc) {
        this.coverKey = coverKey;
        touch(nowUtc);
    }

    /** 검증 완료: CAPTURING → METADATA_RUNNING (메타데이터 작업 등록과 같은 트랜잭션) */
    public void startMetadata(LocalDateTime nowUtc) {
        this.status = ProjectStatus.METADATA_RUNNING;
        touch(nowUtc);
    }

    /** 변환 요청: METADATA_REVIEW → CONVERTING (HWP_EXPORT 작업 등록과 같은 트랜잭션) */
    public void startConversion(LocalDateTime nowUtc) {
        this.status = ProjectStatus.CONVERTING;
        touch(nowUtc);
    }

    /** 최종 승인 (관장): FINAL_REVIEW → COMPLETED, 승인자·시각 기록 */
    public void approve(long reviewerId, LocalDateTime nowUtc) {
        this.status = ProjectStatus.COMPLETED;
        this.finalApprovedBy = reviewerId;
        this.finalApprovedAt = nowUtc;
        touch(nowUtc);
    }

    /** 검수 화면으로 되돌리기 (관장): FINAL_REVIEW → METADATA_REVIEW */
    public void returnToReview(LocalDateTime nowUtc) {
        this.status = ProjectStatus.METADATA_REVIEW;
        touch(nowUtc);
    }

    /** 변환(HWP_EXPORT) 작업이 FAILED로 확정됨 (복구 스케줄러): 제작 담당자가 다시 변환을 요청할 수 있게 METADATA_REVIEW로 */
    public void conversionFailed(LocalDateTime nowUtc) {
        if (status == ProjectStatus.CONVERTING) {
            this.status = ProjectStatus.METADATA_REVIEW;
            touch(nowUtc);
        }
    }

    public void markDeleted(LocalDateTime nowUtc) {
        this.deletedAt = nowUtc;
        touch(nowUtc);
    }

    private void touch(LocalDateTime nowUtc) {
        this.updatedAt = nowUtc;
    }
}
