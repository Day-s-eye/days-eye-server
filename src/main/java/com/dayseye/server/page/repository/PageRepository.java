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
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PageRepository extends JpaRepository<Page, Long> {

    Optional<Page> findByBookIdAndSeq(long bookId, int seq);

    /**
     * 페이지의 책 id만 읽는다 (엔티티를 영속성 컨텍스트에 올리지 않음).
     * 잠그기 전에 엔티티를 먼저 읽어 두면 FOR UPDATE로 다시 읽어도 예전 값이 남기 때문
     */
    @Query("select p.bookId from Page p where p.id = :id")
    Optional<Long> findBookIdById(@Param("id") long id);

    /** 프로젝트·책 행을 잠근 다음에 부른다 (잠금 순서 projects → books → pages → jobs) */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from Page p where p.id = :id")
    Optional<Page> findByIdForUpdate(@Param("id") long id);

    /**
     * 목록: 순번 순. statuses는 비우지 않고 넘긴다 (거르지 않을 때는 전체 상태).
     * since가 있으면 그 시각 이후 바뀐 페이지만 (폴링)
     */
    @Query("""
            select p from Page p
            where p.bookId = :bookId and p.status in :statuses
              and (:since is null or p.updatedAt >= :since)
            order by p.seq
            """)
    List<Page> search(@Param("bookId") long bookId, @Param("statuses") Collection<PageStatus> statuses,
                      @Param("since") LocalDateTime since);

    /** 책의 모든 페이지 (순번 순). 구조 검수에서 n번째 page_mark를 n번째 페이지로 맞출 때 쓴다 */
    List<Page> findByBookIdOrderBySeqAsc(long bookId);

    /** 책의 마지막 순번 (페이지가 없으면 0). 책 행을 잠근 다음에 부른다 */
    @Query("select coalesce(max(p.seq), 0) from Page p where p.bookId = :bookId")
    int maxSeq(@Param("bookId") long bookId);

    /**
     * 사진을 빼낸 뒤 뒤 순번을 하나씩 당긴다 (사진 삭제·이동). 앞 순번부터 바꿔야 (book_id, seq) UNIQUE에 걸리지 않아
     * ORDER BY를 쓰는 SQL로 직접 바꾼다. 빼낸 페이지는 먼저 flush해서 그 순번을 비워 둔다
     */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(value = """
            UPDATE pages SET seq = seq - 1, updated_at = :now
            WHERE book_id = :bookId AND seq > :seq ORDER BY seq
            """, nativeQuery = true)
    int shiftSeqsAfter(@Param("bookId") long bookId, @Param("seq") int seq, @Param("now") LocalDateTime nowUtc);

    /** 검수 화면의 앞뒤 이동 */
    Optional<Page> findFirstByBookIdAndSeqLessThanOrderBySeqDesc(long bookId, int seq);

    Optional<Page> findFirstByBookIdAndSeqGreaterThanOrderBySeqAsc(long bookId, int seq);
}
