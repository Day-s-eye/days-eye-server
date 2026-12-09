package com.dayseye.server.production.repository;

import com.dayseye.server.production.domain.PageStructureReview;
import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PageStructureReviewRepository extends JpaRepository<PageStructureReview, Long> {

    List<PageStructureReview> findByPageIdIn(Collection<Long> pageIds);

    /** 구조가 바뀐 쪽의 확인을 푼다 (책 행을 잠근 다음에). 같은 트랜잭션의 다른 엔티티는 그대로 두려고 컨텍스트를 비우지 않는다 */
    @Modifying(flushAutomatically = true)
    @Query("delete from PageStructureReview r where r.pageId in :pageIds")
    int deleteByPageIds(@Param("pageIds") Collection<Long> pageIds);
}
