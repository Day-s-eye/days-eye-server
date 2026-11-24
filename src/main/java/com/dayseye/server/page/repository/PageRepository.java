package com.dayseye.server.page.repository;

import com.dayseye.server.page.domain.Page;
import com.dayseye.server.page.domain.PageStatus;
import jakarta.persistence.LockModeType;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PageRepository extends JpaRepository<Page, Long> {

    Optional<Page> findByProjectIdAndSeq(long projectId, int seq);

    /**
     * 페이지의 프로젝트 id만 읽는다 (엔티티를 영속성 컨텍스트에 올리지 않음).
     * 잠그기 전에 엔티티를 먼저 읽어 두면 FOR UPDATE로 다시 읽어도 예전 값이 남기 때문
     */
    @Query("select p.projectId from Page p where p.id = :id")
    Optional<Long> findProjectIdById(@Param("id") long id);

    /** 프로젝트 행을 잠근 다음에 부른다 (잠금 순서 projects → pages → jobs) */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from Page p where p.id = :id")
    Optional<Page> findByIdForUpdate(@Param("id") long id);

    /**
     * 목록: 순번 순. statuses는 비우지 않고 넘긴다 (거르지 않을 때는 전체 상태).
     * since가 있으면 그 시각 이후 바뀐 페이지만 (폴링)
     */
    @Query("""
            select p from Page p
            where p.projectId = :projectId and p.status in :statuses
              and (:since is null or p.updatedAt >= :since)
            order by p.seq
            """)
    List<Page> search(@Param("projectId") long projectId, @Param("statuses") Collection<PageStatus> statuses,
                      @Param("since") LocalDateTime since);

    /** 검수 화면의 앞뒤 이동 */
    Optional<Page> findFirstByProjectIdAndSeqLessThanOrderBySeqDesc(long projectId, int seq);

    Optional<Page> findFirstByProjectIdAndSeqGreaterThanOrderBySeqAsc(long projectId, int seq);
}
