package com.dayseye.server.db;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.dayseye.server.IntegrationTest;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

/** Flyway V1~V4가 ERD(docs/erd/days_eye_erd.dbml)와 Note의 추가 제약대로 만들어지는지 확인 */
@IntegrationTest
class FlywayMigrationTest {

    private static final List<String> TABLES = List.of(
            "users", "local_credentials", "social_accounts", "refresh_tokens", "email_codes",
            "projects", "books", "pages", "page_images", "page_texts", "jobs", "job_attempts",
            "metadata_versions", "book_files", "export_logs", "notification_logs", "page_structure_reviews");

    @Autowired
    JdbcTemplate jdbc;

    @Test
    void 테이블_17개가_만들어진다() {
        List<String> tables = jdbc.queryForList("""
                SELECT table_name FROM information_schema.tables
                WHERE table_schema = DATABASE() AND table_name <> 'flyway_schema_history'
                """, String.class);

        assertThat(tables).containsExactlyInAnyOrderElementsOf(TABLES);
    }

    @Test
    void V1부터_V7까지_적용된다() {
        List<String> versions = jdbc.queryForList(
                "SELECT version FROM flyway_schema_history WHERE success = 1 ORDER BY installed_rank", String.class);

        assertThat(versions).containsExactly("1", "2", "3", "4", "5", "6", "7");
    }

    @Test
    void 첫_관리자가_들어간다() {
        Map<String, Object> admin = jdbc.queryForMap("""
                SELECT u.email, u.approval_status, u.role, c.login_id, c.password_hash
                FROM users u JOIN local_credentials c ON c.user_id = u.id
                WHERE c.login_id = 'admin'
                """);

        assertThat(admin.get("email")).isEqualTo("admin@dayseye.local");
        assertThat(admin.get("approval_status")).isEqualTo("APPROVED");
        assertThat(admin.get("role")).isEqualTo("ADMIN");
        assertThat((String) admin.get("password_hash")).startsWith("$2");
    }

    @Test
    void updated_at은_수정할_때_자동_갱신된다() {
        List<String> tables = jdbc.queryForList("""
                SELECT table_name FROM information_schema.columns
                WHERE table_schema = DATABASE() AND column_name = 'updated_at'
                  AND LOWER(extra) LIKE '%on update current_timestamp%'
                """, String.class);

        assertThat(tables).containsExactlyInAnyOrder("users", "local_credentials", "projects", "books", "pages", "jobs");
    }

    @Test
    @Transactional
    void 같은_대상의_작업은_대기_중에_하나만_등록된다() {
        long bookId = newBook();
        jdbc.update("INSERT INTO jobs (type, book_id) VALUES ('METADATA', ?)", bookId);

        assertThatThrownBy(() -> jdbc.update("INSERT INTO jobs (type, book_id) VALUES ('METADATA', ?)", bookId))
                .isInstanceOf(DuplicateKeyException.class)
                .hasMessageContaining("uk_jobs_active");

        // 끝난 작업은 active_key가 NULL이 되어 같은 대상을 다시 등록할 수 있다
        jdbc.update("UPDATE jobs SET status = 'DONE' WHERE book_id = ?", bookId);
        jdbc.update("INSERT INTO jobs (type, book_id) VALUES ('METADATA', ?)", bookId);
    }

    @Test
    @Transactional
    void 작업_종류별_대상_규칙을_CHECK로_막는다() {
        long bookId = newBook();
        long pageId = newPage(bookId, 1);
        long imageId = newImage(pageId);

        // OCR은 페이지·사진 필수
        assertThatThrownBy(() -> jdbc.update("INSERT INTO jobs (type, book_id) VALUES ('OCR', ?)", bookId))
                .isInstanceOf(DataAccessException.class)
                .hasMessageContaining("ck_jobs_target");
        // METADATA는 페이지·사진이 있으면 안 됨
        assertThatThrownBy(() -> jdbc.update(
                "INSERT INTO jobs (type, book_id, page_id, image_id) VALUES ('METADATA', ?, ?, ?)",
                bookId, pageId, imageId))
                .isInstanceOf(DataAccessException.class)
                .hasMessageContaining("ck_jobs_target");

        jdbc.update("INSERT INTO jobs (type, book_id, page_id, image_id) VALUES ('OCR', ?, ?, ?)",
                bookId, pageId, imageId);
    }

    @Test
    @Transactional
    void 페이지와_작업은_같은_페이지의_사진만_가리킬_수_있다() {
        long bookId = newBook();
        long pageA = newPage(bookId, 1);
        long pageB = newPage(bookId, 2);
        long imageOfA = newImage(pageA);

        jdbc.update("UPDATE pages SET current_image_id = ? WHERE id = ?", imageOfA, pageA);

        assertThatThrownBy(() -> jdbc.update("UPDATE pages SET current_image_id = ? WHERE id = ?", imageOfA, pageB))
                .isInstanceOf(DataAccessException.class)
                .hasMessageContaining("fk_pages_current_image");
        assertThatThrownBy(() -> jdbc.update(
                "INSERT INTO jobs (type, book_id, page_id, image_id) VALUES ('OCR', ?, ?, ?)",
                bookId, pageB, imageOfA))
                .isInstanceOf(DataAccessException.class)
                .hasMessageContaining("fk_jobs_image");
    }

    private long adminId() {
        return jdbc.queryForObject("SELECT user_id FROM local_credentials WHERE login_id = 'admin'", Long.class);
    }

    /** 프로젝트와 그 안의 책 한 권을 넣고 책 id를 돌려준다 */
    private long newBook() {
        jdbc.update("INSERT INTO projects (owner_id, name) VALUES (?, '테스트 프로젝트')", adminId());
        jdbc.update("INSERT INTO books (project_id, title) VALUES (?, '테스트 도서')", lastInsertId());
        return lastInsertId();
    }

    private long newPage(long bookId, int seq) {
        jdbc.update("INSERT INTO pages (book_id, seq) VALUES (?, ?)", bookId, seq);
        return lastInsertId();
    }

    private long newImage(long pageId) {
        jdbc.update("""
                INSERT INTO page_images (page_id, version, image_key, thumb_key, capture_mode, uploaded_by)
                VALUES (?, 1, 'img', 'thumb', 'SINGLE', ?)
                """, pageId, adminId());
        return lastInsertId();
    }

    private long lastInsertId() {
        return jdbc.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
    }
}
