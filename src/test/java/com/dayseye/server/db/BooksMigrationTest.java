package com.dayseye.server.db;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.dayseye.server.IntegrationTest;
import com.dayseye.server.common.config.AdminSeedProperties;
import java.util.Map;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.mysql.MySQLContainer;

/**
 * V4(한 프로젝트에 여러 권)가 이미 데이터가 있는 DB(운영)에서 제대로 옮기는지:
 * 빈 스키마에 V3까지 적용 → 예전 모양으로 프로젝트·페이지·작업·메타데이터·완성 파일·메일 기록을 넣고 → V4 적용 → 확인.
 */
@IntegrationTest
class BooksMigrationTest {

    private static final String SCHEMA = "v4_migration_check";

    @Autowired
    MySQLContainer mysql;
    @Autowired
    AdminSeedProperties admin;

    @Test
    void 기존_프로젝트는_같은_id의_책_한_권으로_옮겨지고_하위_행은_값_그대로_책을_가리킨다() {
        JdbcTemplate root = new JdbcTemplate(dataSource(""));
        root.execute("DROP DATABASE IF EXISTS " + SCHEMA);
        root.execute("CREATE DATABASE " + SCHEMA);
        DriverManagerDataSource dataSource = dataSource(SCHEMA);
        JdbcTemplate jdbc = new JdbcTemplate(dataSource);

        flyway(dataSource, "3").migrate();
        long owner = jdbc.queryForObject("SELECT id FROM users LIMIT 1", Long.class);
        jdbc.update("""
                INSERT INTO projects (id, owner_id, name, book_title, author, publisher, isbn, cover_key, status,
                                      final_approved_by, final_approved_at, created_at, updated_at)
                VALUES (7, ?, '1차', '어린 왕자', '생텍쥐페리', '열린책들', '9788932917245', 'projects/7/cover.jpg', 'COMPLETED',
                        ?, '2026-11-20 01:00:00', '2026-11-01 00:00:00', '2026-11-20 01:00:00')
                """, owner, owner);
        jdbc.update("""
                INSERT INTO projects (id, owner_id, name, book_title, status, deleted_at)
                VALUES (8, ?, '지운 것', '지운 책', 'CAPTURING', '2026-11-21 00:00:00')
                """, owner);
        jdbc.update("INSERT INTO pages (id, project_id, seq, status) VALUES (70, 7, 1, 'VERIFIED')");
        jdbc.update("INSERT INTO jobs (id, type, project_id, status) VALUES (700, 'METADATA', 7, 'DONE')");
        jdbc.update("INSERT INTO jobs (id, type, project_id, status) VALUES (800, 'METADATA', 8, 'PENDING')");
        jdbc.update("""
                INSERT INTO metadata_versions (id, project_id, version, source, s3_key, job_id)
                VALUES (71, 7, 1, 'RULE', 'projects/7/metadata/v1.json', 700)
                """);
        jdbc.update("""
                INSERT INTO book_files (id, project_id, version, metadata_version_id, format, s3_key)
                VALUES (72, 7, 1, 71, 'HWPX', 'projects/7/books/v1.hwpx')
                """);
        jdbc.update("""
                INSERT INTO notification_logs (type, user_id, email, project_id, status)
                VALUES ('BUILD_DONE', ?, 'owner@example.com', 7, 'SENT')
                """, owner);

        flyway(dataSource, "latest").migrate();

        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM books", Integer.class)).isEqualTo(2);
        Map<String, Object> book = jdbc.queryForMap("SELECT * FROM books WHERE id = 7");
        assertThat(book).containsEntry("project_id", 7L).containsEntry("title", "어린 왕자").containsEntry("author", "생텍쥐페리")
                .containsEntry("publisher", "열린책들").containsEntry("isbn", "9788932917245")
                .containsEntry("cover_key", "projects/7/cover.jpg").containsEntry("status", "COMPLETED")
                .containsEntry("final_approved_by", owner).containsEntry("deleted_at", null);
        assertThat(book.get("final_approved_at").toString()).startsWith("2026-11-20T01:00");
        assertThat(jdbc.queryForMap("SELECT name, deleted_at FROM projects WHERE id = 8").get("deleted_at")).isNotNull();
        assertThat(jdbc.queryForList("""
                SELECT column_name FROM information_schema.columns WHERE table_schema = ? AND table_name = 'projects'
                """, String.class, SCHEMA)).containsExactlyInAnyOrder("id", "owner_id", "name", "deleted_at", "created_at", "updated_at");

        assertThat(jdbc.queryForObject("SELECT book_id FROM pages WHERE id = 70", Long.class)).isEqualTo(7L);
        assertThat(jdbc.queryForObject("SELECT book_id FROM metadata_versions WHERE id = 71", Long.class)).isEqualTo(7L);
        assertThat(jdbc.queryForObject("SELECT book_id FROM book_files WHERE id = 72", Long.class)).isEqualTo(7L);
        assertThat(jdbc.queryForObject("SELECT book_id FROM notification_logs LIMIT 1", Long.class)).isEqualTo(7L);
        assertThat(jdbc.queryForObject("SELECT active_key FROM jobs WHERE id = 800", String.class)).isEqualTo("METADATA:8:0");
        assertThat(jdbc.queryForObject("SELECT active_key FROM jobs WHERE id = 700", String.class)).isNull();
        // 다시 만든 active_key UNIQUE가 그대로 중복 등록을 막는다
        assertThatThrownBy(() -> jdbc.update("INSERT INTO jobs (type, book_id) VALUES ('METADATA', 8)"))
                .isInstanceOf(DuplicateKeyException.class);
        // 새 책 id는 옮긴 id 뒤부터
        jdbc.update("INSERT INTO books (project_id, title) VALUES (7, '2권')");
        assertThat(jdbc.queryForObject("SELECT MAX(id) FROM books", Long.class)).isGreaterThan(8L);
        assertThat(jdbc.queryForList("SELECT withdrawn_at FROM users", Object.class)).containsOnlyNulls();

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
