package com.dayseye.server.production.repository;

import com.dayseye.server.production.domain.FileFormat;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/** 메타데이터 버전·완성 파일 조회 (책 상세용). 제작 API와 엔티티는 6단계에서 만든다 */
@Repository
public class ProductionQueryRepository {

    private final NamedParameterJdbcTemplate jdbc;

    public ProductionQueryRepository(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** 최신 메타데이터 버전 번호. 아직 없으면 empty */
    public Optional<Integer> findLatestMetadataVersion(long bookId) {
        Integer version = jdbc.queryForObject("SELECT MAX(version) FROM metadata_versions WHERE book_id = :bookId",
                Map.of("bookId", bookId), Integer.class);
        return Optional.ofNullable(version);
    }

    /** 최신 완성 파일. 아직 없으면 empty */
    public Optional<LatestBookFile> findLatestBookFile(long bookId) {
        List<LatestBookFile> rows = jdbc.query("""
                SELECT version, format, created_at FROM book_files
                WHERE book_id = :bookId ORDER BY version DESC LIMIT 1
                """, Map.of("bookId", bookId), (rs, i) -> new LatestBookFile(
                rs.getInt("version"), FileFormat.valueOf(rs.getString("format")),
                rs.getObject("created_at", LocalDateTime.class)));
        return rows.stream().findFirst();
    }

    /** @param createdAt UTC */
    public record LatestBookFile(int version, FileFormat format, LocalDateTime createdAt) {
    }
}
