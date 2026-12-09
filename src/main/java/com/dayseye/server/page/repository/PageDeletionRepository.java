package com.dayseye.server.page.repository;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * 사진 삭제(페이지 실제 삭제)용 SQL. pages ↔ page_images가 서로 외래키로 묶여 있고 page_texts·jobs가 사진을 가리키므로
 * 지우는 순서가 정해져 있다: page_texts → (jobs, JobRepository) → pages.current_image_id 비움 → page_images → pages.
 * 프로젝트·책·페이지·작업 행을 잠근 다음에 부른다.
 */
@Repository
public class PageDeletionRepository {

    private final NamedParameterJdbcTemplate jdbc;

    public PageDeletionRepository(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** 페이지의 모든 버전 사진의 S3 키 (원본, 썸네일). 커밋 뒤에 지운다 */
    public List<String> findImageKeys(long pageId) {
        List<String> keys = new ArrayList<>();
        jdbc.query("SELECT image_key, thumb_key FROM page_images WHERE page_id = :pageId", Map.of("pageId", pageId), rs -> {
            keys.add(rs.getString("image_key"));
            keys.add(rs.getString("thumb_key"));
        });
        return keys;
    }

    /** 텍스트 이력 삭제 (작업을 가리키므로 작업보다 먼저) */
    public void deleteTexts(long pageId) {
        jdbc.update("DELETE FROM page_texts WHERE page_id = :pageId", Map.of("pageId", pageId));
    }

    /** 사진·페이지 삭제 (텍스트와 작업을 지운 다음에) */
    public void deleteImagesAndPage(long pageId) {
        Map<String, Long> params = Map.of("pageId", pageId);
        jdbc.update("UPDATE pages SET current_image_id = NULL WHERE id = :pageId", params);
        jdbc.update("DELETE FROM page_structure_reviews WHERE page_id = :pageId", params);   // 촬영 단계라 보통 없음
        jdbc.update("DELETE FROM page_images WHERE page_id = :pageId", params);
        jdbc.update("DELETE FROM pages WHERE id = :pageId", params);
    }
}
