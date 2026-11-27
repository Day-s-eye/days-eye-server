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
 * 책별 페이지 상태 개수 (진행률, 상세의 pageCounts).
 * 여러 책을 한 번의 GROUP BY로 센다 (목록 화면에서 책마다 따로 세지 않도록).
 */
@Repository
public class PageCountRepository {

    private final NamedParameterJdbcTemplate jdbc;

    public PageCountRepository(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** 책 id → (상태 → 개수). 페이지가 없는 상태는 0 */
    public Map<Long, Map<PageStatus, Integer>> countByStatus(Collection<Long> bookIds) {
        Map<Long, Map<PageStatus, Integer>> result = new HashMap<>();
        for (Long id : bookIds) {
            result.put(id, emptyCounts());
        }
        if (bookIds.isEmpty()) {
            return result;
        }
        List<Map<String, Object>> rows = jdbc.queryForList("""
                SELECT book_id, status, COUNT(*) AS cnt FROM pages
                WHERE book_id IN (:ids) GROUP BY book_id, status
                """, Map.of("ids", bookIds));
        for (Map<String, Object> row : rows) {
            long bookId = ((Number) row.get("book_id")).longValue();
            PageStatus status = PageStatus.valueOf((String) row.get("status"));
            result.get(bookId).put(status, ((Number) row.get("cnt")).intValue());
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
