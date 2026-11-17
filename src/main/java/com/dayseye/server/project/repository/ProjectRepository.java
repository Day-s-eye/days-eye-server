package com.dayseye.server.project.repository;

import com.dayseye.server.project.domain.Project;
import com.dayseye.server.project.domain.ProjectStatus;
import jakarta.persistence.LockModeType;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ProjectRepository extends JpaRepository<Project, Long> {

    /** 삭제되지 않은 프로젝트 (조회용, 잠그지 않음) */
    @Query("select p from Project p where p.id = :id and p.deletedAt is null")
    Optional<Project> findActive(@Param("id") long id);

    /**
     * 프로젝트 아래를 바꾸는 모든 API가 가장 먼저 잡는 잠금 (SELECT … WHERE id=? AND deleted_at IS NULL FOR UPDATE).
     * 잠금 순서는 projects → pages → jobs로 고정한다.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from Project p where p.id = :id and p.deletedAt is null")
    Optional<Project> findActiveForUpdate(@Param("id") long id);

    /**
     * 목록: 삭제 제외. ownerId가 있으면 그 사람 것만(제작 담당자), status가 있으면 그 단계만,
     * pattern이 있으면 프로젝트명·도서명·저자에서 부분 일치. 정렬·페이지는 pageable.
     */
    @Query("""
            select p from Project p
            where p.deletedAt is null
              and (:ownerId is null or p.ownerId = :ownerId)
              and (:status is null or p.status = :status)
              and (:pattern is null
                   or p.name like :pattern escape '!'
                   or p.bookTitle like :pattern escape '!'
                   or p.author like :pattern escape '!')
            """)
    Page<Project> search(@Param("ownerId") Long ownerId, @Param("status") ProjectStatus status,
                         @Param("pattern") String pattern, Pageable pageable);
}
