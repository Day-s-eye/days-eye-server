package com.dayseye.server.page.repository;

import com.dayseye.server.page.domain.PageText;
import com.dayseye.server.page.domain.TextKind;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PageTextRepository extends JpaRepository<PageText, Long> {

    /** 현재 사진 기준 최신 버전 (사람이 고친 것 포함) */
    Optional<PageText> findFirstByPageIdAndImageIdOrderByVersionDesc(long pageId, long imageId);

    /** 현재 사진의 종류별 최신 버전 (OCR 결과, 교열 결과) */
    Optional<PageText> findFirstByPageIdAndImageIdAndKindOrderByVersionDesc(long pageId, long imageId, TextKind kind);

    List<PageText> findAllByPageIdAndImageIdOrderByVersionDesc(long pageId, long imageId);

    List<PageText> findAllByPageIdOrderByVersionDesc(long pageId);

    /** 페이지의 마지막 텍스트 버전 (없으면 0). 버전은 재촬영해도 페이지 안에서 이어진다 */
    @Query("select coalesce(max(t.version), 0) from PageText t where t.pageId = :pageId")
    int maxVersion(@Param("pageId") long pageId);
}
