package com.dayseye.server.page.repository;

import com.dayseye.server.page.domain.PageImage;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PageImageRepository extends JpaRepository<PageImage, Long> {

    /** 페이지의 마지막 사진 버전 (없으면 0). 재촬영의 다음 버전 = 이 값 + 1 */
    @Query("select coalesce(max(i.version), 0) from PageImage i where i.pageId = :pageId")
    int maxVersion(@Param("pageId") long pageId);

    List<PageImage> findAllByPageId(long pageId);

    /** 같은 사람이 같은 참조값(clientRef)으로 이미 올린 사진 */
    Optional<PageImage> findByUploadedByAndClientRef(long uploadedBy, String clientRef);
}
