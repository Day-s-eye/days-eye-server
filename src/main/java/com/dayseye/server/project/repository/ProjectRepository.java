package com.dayseye.server.project.repository;

import com.dayseye.server.project.domain.Project;
import jakarta.persistence.LockModeType;
import java.util.List;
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
     * 프로젝트 아래(책·페이지·작업)를 바꾸는 모든 API가 가장 먼저 잡는 잠금 (SELECT … WHERE id=? AND deleted_at IS NULL FOR UPDATE).
     * 잠금 순서는 projects → books → pages → jobs로 고정한다.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from Project p where p.id = :id and p.deletedAt is null")
    Optional<Project> findActiveForUpdate(@Param("id") long id);

    /** 회원 탈퇴: 그 사람의 (삭제되지 않은) 프로젝트 id. 엔티티를 먼저 읽어 두지 않으려고 id만 */
    @Query("select p.id from Project p where p.ownerId = :ownerId and p.deletedAt is null order by p.id")
    List<Long> findActiveIdsByOwnerId(@Param("ownerId") long ownerId);

    /**
     * 목록: 삭제 제외. ownerId가 있으면 그 사람 것만(제작 담당자),
     * pattern이 있으면 프로젝트명 또는 그 안의 (삭제되지 않은) 책 제목·저자에서 부분 일치. 정렬·페이지는 pageable.
     */
    @Query("""
            select p from Project p
            where p.deletedAt is null
              and (:ownerId is null or p.ownerId = :ownerId)
              and (:pattern is null
                   or p.name like :pattern escape '!'
                   or exists (select b.id from Book b
                              where b.projectId = p.id and b.deletedAt is null
                                and (b.title like :pattern escape '!' or b.author like :pattern escape '!')))
            """)
    Page<Project> search(@Param("ownerId") Long ownerId, @Param("pattern") String pattern, Pageable pageable);
}
