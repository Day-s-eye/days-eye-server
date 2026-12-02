package com.dayseye.server.book.repository;

import com.dayseye.server.book.domain.Book;
import jakarta.persistence.LockModeType;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface BookRepository extends JpaRepository<Book, Long> {

    /** 삭제되지 않은 책 (프로젝트도 삭제되지 않음). 조회용, 잠그지 않음 */
    @Query("""
            select b from Book b
            where b.id = :id and b.deletedAt is null
              and exists (select p.id from Project p where p.id = b.projectId and p.deletedAt is null)
            """)
    Optional<Book> findActive(@Param("id") long id);

    /**
     * 프로젝트 행을 잠근 다음에 부른다 (잠금 순서 projects → books → pages → jobs).
     * 하위 질의의 projects 행은 잠그지 않는다 (MySQL은 바깥 FOR UPDATE를 하위 질의에 적용하지 않음)
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            select b from Book b
            where b.id = :id and b.deletedAt is null
              and exists (select p.id from Project p where p.id = b.projectId and p.deletedAt is null)
            """)
    Optional<Book> findActiveForUpdate(@Param("id") long id);

    /**
     * 책의 프로젝트 id만 읽는다 (엔티티를 영속성 컨텍스트에 올리지 않음).
     * 잠그기 전에 엔티티를 먼저 읽어 두면 FOR UPDATE로 다시 읽어도 예전 값이 남기 때문
     */
    /** 이 사용자의 (삭제되지 않은) 프로젝트에 완료되지 않은 책이 있는지. 관리자로 바꾸기 전 확인 */
    @Query("""
            select count(b) > 0 from Book b
            where b.deletedAt is null and b.status <> com.dayseye.server.book.domain.BookStatus.COMPLETED
              and exists (select p.id from Project p where p.id = b.projectId and p.ownerId = :ownerId and p.deletedAt is null)
            """)
    boolean existsUnfinishedOfOwner(@Param("ownerId") long ownerId);

    @Query("select b.projectId from Book b where b.id = :id")
    Optional<Long> findProjectIdById(@Param("id") long id);

    /** 책들의 [책 id, 프로젝트 id] (잠그기 전에 어느 프로젝트를 잠글지 정하려고 id만) */
    @Query("select b.id, b.projectId from Book b where b.id in :ids")
    List<Object[]> findProjectIdsByIds(@Param("ids") Collection<Long> ids);

    /** 프로젝트의 책 (삭제 제외, 추가한 순서) */
    @Query("select b from Book b where b.projectId = :projectId and b.deletedAt is null order by b.id")
    List<Book> findActiveByProjectId(@Param("projectId") long projectId);

    /** 프로젝트의 책을 잠근다 (삭제 제외, 프로젝트 행을 잠근 다음에) */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select b from Book b where b.projectId = :projectId and b.deletedAt is null order by b.id")
    List<Book> findActiveByProjectIdForUpdate(@Param("projectId") long projectId);

    /** 프로젝트별 [프로젝트 id, 책 수, 완료된 책 수] (삭제 제외). 책이 없는 프로젝트는 행이 없다 */
    @Query("""
            select b.projectId, count(b), sum(case when b.status = com.dayseye.server.book.domain.BookStatus.COMPLETED then 1 else 0 end)
            from Book b
            where b.projectId in :projectIds and b.deletedAt is null
            group by b.projectId
            """)
    List<Object[]> countByProject(@Param("projectIds") Collection<Long> projectIds);
}
