package com.dayseye.server.book;

import static com.dayseye.server.support.ApiAssertions.assertError;
import static org.assertj.core.api.Assertions.assertThat;

import com.dayseye.server.IntegrationTest;
import com.dayseye.server.support.ApiClient;
import com.dayseye.server.support.TestProjects;
import com.dayseye.server.support.TestProjects.LoggedIn;
import com.dayseye.server.user.domain.UserRole;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.env.Environment;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.JsonNode;

/** POST·GET /projects/{projectId}/books, GET /books/{bookId} */
@IntegrationTest
class BookApiTest {

    private static final String BOOKS = TestProjects.BOOKS;

    @Autowired
    Environment environment;
    @Autowired
    JdbcTemplate jdbc;

    ApiClient api;
    LoggedIn producer;
    long projectId;

    @BeforeEach
    void setUp() {
        api = new ApiClient(environment);
        producer = TestProjects.user(api, jdbc, UserRole.PRODUCER);
        projectId = TestProjects.create(api, producer, "어린왕자 시리즈");
    }

    // ── 추가 ──

    @Test
    void 추가하면_촬영_중으로_시작하고_주인은_프로젝트_주인이다() {
        JsonNode book = TestProjects.addBook(api, producer, projectId, Map.of("title", "어린 왕자",
                "author", "앙투안 드 생텍쥐페리", "publisher", "열린책들", "isbn", "9788932917245", "publishYear", 2015));

        assertThat(book.get("status").asString()).isEqualTo("CAPTURING");
        assertThat(book.get("publishYear").asInt()).isEqualTo(2015);
        assertThat(jdbc.queryForObject("SELECT publish_year FROM books WHERE id = ?", Integer.class, book.get("id").asLong()))
                .isEqualTo(2015);
        assertThat(book.get("projectId").asLong()).isEqualTo(projectId);
        assertThat(book.get("projectName").asString()).isEqualTo("어린왕자 시리즈");
        assertThat(book.get("owner").get("id").asLong()).isEqualTo(producer.userId());
        assertThat(book.get("isbn").asString()).isEqualTo("9788932917245");
        assertThat(book.get("coverUrl").isNull()).isTrue();
        assertThat(book.get("progress").toString()).isEqualTo("{\"totalPages\":0,\"verifiedPages\":0,\"percent\":0}");
        assertThat(book.get("pageCounts").propertyNames()).containsExactly(
                "UPLOADED", "OCR_DONE", "PROOF_DONE", "VERIFIED", "RETAKE_REQUESTED", "CORRECTION_PENDING");
        for (String nullField : List.of("currentJob", "latestMetadataVersion", "latestBookFile", "finalApprovedBy", "finalApprovedAt")) {
            assertThat(book.get(nullField).isNull()).as(nullField).isTrue();
        }
        assertThat(book.get("createdAt").asString()).endsWith("+09:00");
        assertThat(jdbc.queryForObject("SELECT status FROM books WHERE id = ?", String.class, book.get("id").asLong()))
                .isEqualTo("CAPTURING");
    }

    @Test
    void 주인만_추가할_수_있고_없거나_삭제된_프로젝트는_404() {
        String body = ApiClient.body(Map.of("title", "t"));
        LoggedIn other = TestProjects.user(api, jdbc, UserRole.PRODUCER);
        LoggedIn admin = TestProjects.user(api, jdbc, UserRole.ADMIN);
        String path = TestProjects.PROJECTS + "/" + projectId + "/books";

        assertError(api.send("POST", path, body, other.accessToken()), 403, "FORBIDDEN");
        assertError(api.send("POST", path, body, admin.accessToken()), 403, "FORBIDDEN");
        assertError(api.send("POST", TestProjects.PROJECTS + "/99999999/books", body, producer.accessToken()), 404, "PROJECT_NOT_FOUND");
        jdbc.update("UPDATE projects SET deleted_at = UTC_TIMESTAMP() WHERE id = ?", projectId);
        assertError(api.send("POST", path, body, producer.accessToken()), 404, "PROJECT_NOT_FOUND");
    }

    @Test
    void 입력_규칙에_맞지_않으면_400과_항목별_사유() {
        Map<String, Object> body = new HashMap<>();
        body.put("title", " ");
        body.put("isbn", "978-89-329");
        body.put("publishYear", 999);

        JsonNode error = assertError(api.send("POST", TestProjects.PROJECTS + "/" + projectId + "/books", ApiClient.body(body),
                producer.accessToken()), 400, "INVALID_INPUT");

        assertThat(fieldNames(error)).containsExactlyInAnyOrder("title", "isbn", "publishYear");
    }

    // ── 목록 ──

    @Test
    void 목록은_추가한_순서로_삭제된_책은_빼고_주인과_관리자만_본다() {
        long first = TestProjects.addBook(api, producer, projectId, "1권");
        long deleted = TestProjects.addBook(api, producer, projectId, "지운 책");
        long third = TestProjects.addBook(api, producer, projectId, "3권");
        jdbc.update("UPDATE books SET deleted_at = UTC_TIMESTAMP() WHERE id = ?", deleted);
        String path = TestProjects.PROJECTS + "/" + projectId + "/books";
        LoggedIn other = TestProjects.user(api, jdbc, UserRole.PRODUCER);
        LoggedIn admin = TestProjects.user(api, jdbc, UserRole.ADMIN);

        JsonNode items = ApiClient.json(api.get(path, producer.accessToken())).get("items");

        assertThat(items).extracting(i -> i.get("id").asLong()).containsExactly(first, third);
        assertThat(api.get(path, admin.accessToken()).statusCode()).isEqualTo(200);
        assertError(api.get(path, other.accessToken()), 403, "FORBIDDEN");
    }

    @Test
    void 책이_없으면_빈_목록() {
        JsonNode list = ApiClient.json(api.get(TestProjects.PROJECTS + "/" + projectId + "/books", producer.accessToken()));

        assertThat(list.get("items")).isEmpty();
    }

    // ── 상세 ──

    @Test
    void 상세는_주인과_관리자만_볼_수_있다() {
        long bookId = TestProjects.addBook(api, producer, projectId, "상세권한");
        LoggedIn otherProducer = TestProjects.user(api, jdbc, UserRole.PRODUCER);
        LoggedIn admin = TestProjects.user(api, jdbc, UserRole.ADMIN);

        assertThat(api.get(BOOKS + "/" + bookId, producer.accessToken()).statusCode()).isEqualTo(200);
        assertThat(api.get(BOOKS + "/" + bookId, admin.accessToken()).statusCode()).isEqualTo(200);
        assertError(api.get(BOOKS + "/" + bookId, otherProducer.accessToken()), 403, "FORBIDDEN");
    }

    @Test
    void 없거나_삭제된_책은_404() {
        long bookId = TestProjects.addBook(api, producer, projectId, "삭제됨");
        jdbc.update("UPDATE books SET deleted_at = UTC_TIMESTAMP() WHERE id = ?", bookId);

        assertError(api.get(BOOKS + "/" + bookId, producer.accessToken()), 404, "BOOK_NOT_FOUND");
        assertError(api.get(BOOKS + "/99999999", producer.accessToken()), 404, "BOOK_NOT_FOUND");
    }

    @Test
    void 페이지_상태별_개수와_진행률은_책마다_계산한다() {
        long bookId = TestProjects.addBook(api, producer, projectId, "진행률");
        long otherBook = TestProjects.addBook(api, producer, projectId, "다른 권");
        TestProjects.insertPages(jdbc, bookId, "VERIFIED", 1);
        TestProjects.insertPages(jdbc, bookId, "PROOF_DONE", 1);
        TestProjects.insertPages(jdbc, bookId, "UPLOADED", 1);
        TestProjects.insertPages(jdbc, otherBook, "VERIFIED", 5);

        JsonNode book = ApiClient.json(api.get(BOOKS + "/" + bookId, producer.accessToken()));

        assertThat(book.get("progress").get("totalPages").asInt()).isEqualTo(3);
        assertThat(book.get("progress").get("verifiedPages").asInt()).isEqualTo(1);
        assertThat(book.get("progress").get("percent").asInt()).isEqualTo(33);
        assertThat(book.get("pageCounts").get("PROOF_DONE").asInt()).isEqualTo(1);
        assertThat(book.get("pageCounts").get("CORRECTION_PENDING").asInt()).isZero();
    }

    @Test
    void currentJob은_가장_최근_책_작업이_대기_진행_실패일_때만_보여준다() {
        long bookId = TestProjects.addBook(api, producer, projectId, "작업");
        String path = BOOKS + "/" + bookId;

        TestProjects.insertBookJob(jdbc, bookId, "METADATA", "DONE", null, -30);
        assertThat(ApiClient.json(api.get(path, producer.accessToken())).get("currentJob").isNull()).isTrue();

        TestProjects.insertBookJob(jdbc, bookId, "HWP_EXPORT", "FAILED", "변환기 오류", -20);
        JsonNode failed = ApiClient.json(api.get(path, producer.accessToken())).get("currentJob");
        assertThat(failed.toString()).isEqualTo("{\"type\":\"HWP_EXPORT\",\"status\":\"FAILED\",\"lastError\":\"변환기 오류\"}");

        TestProjects.insertBookJob(jdbc, bookId, "HWP_EXPORT", "RUNNING", "예전 실패 사유", -10);
        JsonNode running = ApiClient.json(api.get(path, producer.accessToken())).get("currentJob");
        assertThat(running.get("status").asString()).isEqualTo("RUNNING");
        assertThat(running.get("lastError").isNull()).isTrue();

        TestProjects.insertBookJob(jdbc, bookId, "METADATA", "CANCELED", null, 0);
        assertThat(ApiClient.json(api.get(path, producer.accessToken())).get("currentJob").isNull()).isTrue();
    }

    @Test
    void 최신_메타데이터_버전과_완성_파일과_최종_승인자를_보여준다() {
        long bookId = TestProjects.addBook(api, producer, projectId, "완성");
        for (int version = 1; version <= 2; version++) {
            jdbc.update("INSERT INTO metadata_versions (book_id, version, source, s3_key) VALUES (?, ?, 'RULE', ?)",
                    bookId, version, "books/" + bookId + "/metadata/v" + version + ".json");
        }
        long metadataId = jdbc.queryForObject("SELECT MAX(id) FROM metadata_versions WHERE book_id = ?", Long.class, bookId);
        jdbc.update("""
                INSERT INTO book_files (book_id, version, metadata_version_id, format, s3_key, created_at)
                VALUES (?, 1, ?, 'HWPX', 'k', '2026-11-17 01:00:00')
                """, bookId, metadataId);
        jdbc.update("""
                UPDATE books SET status = 'COMPLETED', final_approved_by = ?, final_approved_at = '2026-11-17 02:00:00'
                WHERE id = ?
                """, producer.userId(), bookId);

        JsonNode book = ApiClient.json(api.get(BOOKS + "/" + bookId, producer.accessToken()));

        assertThat(book.get("latestMetadataVersion").asInt()).isEqualTo(2);
        assertThat(book.get("latestBookFile").toString())
                .isEqualTo("{\"version\":1,\"format\":\"HWPX\",\"createdAt\":\"2026-11-17T10:00:00+09:00\"}");
        assertThat(book.get("finalApprovedBy").get("id").asLong()).isEqualTo(producer.userId());
        assertThat(book.get("finalApprovedAt").asString()).isEqualTo("2026-11-17T11:00:00+09:00");
        assertThat(book.get("status").asString()).isEqualTo("COMPLETED");
    }

    private static List<String> fieldNames(JsonNode error) {
        List<String> fields = new ArrayList<>();
        error.get("fields").forEach(f -> fields.add(f.get("field").asString()));
        return fields;
    }
}
