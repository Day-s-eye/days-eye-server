package com.dayseye.server.project.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDateTime;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.DynamicUpdate;

/**
 * projects: 여러 권을 묶는 단위 (예: 시리즈, 기증 묶음). 진행 상태는 책(books)마다 있다.
 * - 주인(owner)이 그 안의 모든 책의 주인이다. 제작 담당자는 자기 프로젝트만, 관리자는 전체를 본다
 * - 삭제는 deleted_at 기록 (삭제 표시). 삭제된 프로젝트와 그 아래 책·페이지는 모든 API에서 없는 것으로 취급
 * - 프로젝트 아래(책·페이지·작업)를 바꾸는 API는 이 행을 가장 먼저 FOR UPDATE로 잠근다 (projects → books → pages → jobs)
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

    @Column(name = "owner_id", nullable = false, updatable = false)
    private Long ownerId;

    @Column(nullable = false, length = 100)
    private String name;

    @Column(name = "deleted_at")
    private LocalDateTime deletedAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    /** 제작 담당자가 만든다. 만든 사람이 주인이고 책 없이 시작한다 */
    public static Project create(long ownerId, String name, LocalDateTime nowUtc) {
        Project project = new Project();
        project.ownerId = ownerId;
        project.name = name;
        project.createdAt = nowUtc;
        project.updatedAt = nowUtc;
        return project;
    }

    public boolean isOwnedBy(long userId) {
        return ownerId == userId;
    }

    public void rename(String name, LocalDateTime nowUtc) {
        this.name = name;
        this.updatedAt = nowUtc;
    }

    public void markDeleted(LocalDateTime nowUtc) {
        this.deletedAt = nowUtc;
        this.updatedAt = nowUtc;
    }
}
