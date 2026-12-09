package com.dayseye.server.db;

import static org.assertj.core.api.Assertions.assertThat;

import com.dayseye.server.IntegrationTest;
import com.dayseye.server.common.config.AdminSeedProperties;
import java.util.List;
import java.util.Map;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.mysql.MySQLContainer;

/**
 * V7이 데이터가 있는 DB(운영)에서 승인 기록을 제대로 옮기는지: V6까지 적용 → 완료된 책(파일 2개)과 최종 확인 중인 책을 넣고
 * → V7 적용 → 완료된 책의 최신 파일에만 책의 승인 기록이 들어간다.
 */
@IntegrationTest
class ApprovalsMigrationTest {

    private static final String SCHEMA = "v7_migration_check";

    @Autowired
    MySQLContainer mysql;
    @Autowired
    AdminSeedProperties admin;

    @Test
    void 완료된_책의_승인_기록은_최신_파일로_옮겨진다() {
        JdbcTemplate root = new JdbcTemplate(dataSource(""));
        root.execute("DROP DATABASE IF EXISTS " + SCHEMA);
        root.execute("CREATE DATABASE " + SCHEMA);
        DriverManagerDataSource dataSource = dataSource(SCHEMA);
        JdbcTemplate jdbc = new JdbcTemplate(dataSource);

        flyway(dataSource, "6").migrate();
        long owner = jdbc.queryForObject("SELECT id FROM users LIMIT 1", Long.class);
        jdbc.update("INSERT INTO projects (id, owner_id, name) VALUES (1, ?, '묶음')", owner);
        jdbc.update("""
                INSERT INTO books (id, project_id, title, status, final_approved_by, final_approved_at)
                VALUES (10, 1, '완료', 'COMPLETED', ?, '2026-12-01 01:00:00'), (20, 1, '확인 중', 'FINAL_REVIEW', NULL, NULL)
                """, owner);
        jdbc.update("""
                INSERT INTO metadata_versions (id, book_id, version, source, s3_key)
                VALUES (100, 10, 1, 'RULE', 'books/10/metadata/v1.json'), (200, 20, 1, 'RULE', 'books/20/metadata/v1.json')
                """);
        jdbc.update("""
                INSERT INTO book_files (id, book_id, version, metadata_version_id, format, s3_key)
                VALUES (11, 10, 1, 100, 'HWPX', 'books/10/files/v1.hwpx'), (12, 10, 2, 100, 'HWPX', 'books/10/files/v2.hwpx'),
                       (21, 20, 1, 200, 'HWPX', 'books/20/files/v1.hwpx')
                """);

        flyway(dataSource, "latest").migrate();

        List<Map<String, Object>> files = jdbc.queryForList("SELECT id, approved_by, approved_at FROM book_files ORDER BY id");
        assertThat(files.get(0)).containsEntry("approved_by", null).containsEntry("approved_at", null);
        assertThat(files.get(1)).containsEntry("approved_by", owner);
        assertThat(files.get(1).get("approved_at").toString()).startsWith("2026-12-01T01:00");
        assertThat(files.get(2)).containsEntry("approved_by", null);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM page_structure_reviews", Integer.class)).isZero();

        root.execute("DROP DATABASE " + SCHEMA);
    }

    private Flyway flyway(DriverManagerDataSource dataSource, String target) {
        return Flyway.configure()
                .dataSource(dataSource)
                .locations("classpath:db/migration")
                .target(target)
                .placeholders(Map.of("adminLoginId", admin.loginId(), "adminEmail", admin.email(),
                        "adminName", admin.name(), "adminPasswordHash", admin.passwordHash()))
                .load();
    }

    /** 새 스키마를 만들 수 있게 root로 접속 (Testcontainers MySQL의 root 비밀번호는 사용자 비밀번호와 같다) */
    private DriverManagerDataSource dataSource(String schema) {
        String url = mysql.getJdbcUrl().replaceFirst("/" + mysql.getDatabaseName() + "(\\?|$)", "/" + schema + "$1");
        return new DriverManagerDataSource(url, "root", mysql.getPassword());
    }
}
