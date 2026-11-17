package com.dayseye.server.page.repository;

import com.dayseye.server.page.domain.PageStatus;
import java.util.Collection;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * 프로젝트별 페이지 상태 개수 (진행률, 상세의 pageCounts). 페이지 엔티티와 API는 5단계에서 만든다.
 * 여러 프로젝트를 한 번의 GROUP BY로 센다 (목록 화면에서 프로젝트마다 따로 세지 않도록).
 */
@Repository
public class PageCountRepository {

    private final NamedParameterJdbcTemplate jdbc;

    public PageCountRepository(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** 프로젝트 id → (상태 → 개수). 페이지가 없는 상태는 0 */
    public Map<Long, Map<PageStatus, Integer>> countByStatus(Collection<Long> projectIds) {
        Map<Long, Map<PageStatus, Integer>> result = new HashMap<>();
        for (Long id : projectIds) {
            result.put(id, emptyCounts());
        }
        if (projectIds.isEmpty()) {
            return result;
        }
        List<Map<String, Object>> rows = jdbc.queryForList("""
                SELECT project_id, status, COUNT(*) AS cnt FROM pages
                WHERE project_id IN (:ids) GROUP BY project_id, status
                """, Map.of("ids", projectIds));
        for (Map<String, Object> row : rows) {
            long projectId = ((Number) row.get("project_id")).longValue();
            PageStatus status = PageStatus.valueOf((String) row.get("status"));
            result.get(projectId).put(status, ((Number) row.get("cnt")).intValue());
        }
        return result;
    }

    private static Map<PageStatus, Integer> emptyCounts() {
        Map<PageStatus, Integer> counts = new EnumMap<>(PageStatus.class);
        for (PageStatus status : PageStatus.values()) {
            counts.put(status, 0);
        }
        return counts;
    }
}
