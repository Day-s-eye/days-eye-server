package com.dayseye.server.support;

import static org.assertj.core.api.Assertions.assertThat;

import com.dayseye.server.support.TestAccounts.Account;
import com.dayseye.server.user.domain.UserRole;
import java.net.http.HttpResponse;
import java.util.Map;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.JsonNode;

/**
 * 프로젝트·책 테스트 도우미: 역할별 로그인 사용자 만들기, 프로젝트·책 만들기,
 * 상태를 바로 맞추거나 페이지·작업 행을 DB에 바로 넣기 (단계 API를 거치지 않고 특정 상태를 만들 때).
 */
public final class TestProjects {

    public static final String PROJECTS = "/api/v1/projects";
    public static final String BOOKS = "/api/v1/books";

    private TestProjects() {
    }

    /** 로그인한 사용자 (id와 액세스 토큰) */
    public record LoggedIn(long userId, String accessToken) {
    }

    /** 가입 → DB에서 승인(역할 지정) → 로그인 */
    public static LoggedIn user(ApiClient api, JdbcTemplate jdbc, UserRole role) {
        Account account = TestAccounts.signUp(api);
        TestAccounts.approve(jdbc, account.userId(), role);
        return new LoggedIn(account.userId(), TestAccounts.loginOk(api, account).get("accessToken").asString());
    }

    public static JsonNode create(ApiClient api, LoggedIn owner, Map<String, ?> body) {
        HttpResponse<String> response = api.send("POST", PROJECTS, ApiClient.body(body), owner.accessToken());
        assertThat(response.statusCode()).as(response.body()).isEqualTo(201);
        return ApiClient.json(response);
    }

    /** 프로젝트만 만든다 (책 없음). 프로젝트 id */
    public static long create(ApiClient api, LoggedIn owner, String name) {
        return create(api, owner, Map.of("name", name)).get("id").asLong();
    }

    public static JsonNode addBook(ApiClient api, LoggedIn owner, long projectId, Map<String, ?> body) {
        HttpResponse<String> response = api.send("POST", PROJECTS + "/" + projectId + "/books", ApiClient.body(body),
                owner.accessToken());
        assertThat(response.statusCode()).as(response.body()).isEqualTo(201);
        return ApiClient.json(response);
    }

    /** 프로젝트 안에 책 한 권 추가 (제목 = title). 책 id */
    public static long addBook(ApiClient api, LoggedIn owner, long projectId, String title) {
        return addBook(api, owner, projectId, Map.of("title", title)).get("id").asLong();
    }

    /** 프로젝트(이름 name)를 만들고 책 한 권(제목 "name 도서")을 넣는다. 책 id */
    public static long book(ApiClient api, LoggedIn owner, String name) {
        return addBook(api, owner, create(api, owner, name), name + " 도서");
    }

    public static long projectIdOf(JdbcTemplate jdbc, long bookId) {
        return jdbc.queryForObject("SELECT project_id FROM books WHERE id = ?", Long.class, bookId);
    }

    /** 페이지 행을 상태별로 넣는다 (사진 없이) */
    public static void insertPages(JdbcTemplate jdbc, long bookId, String status, int count) {
        Integer maxSeq = jdbc.queryForObject("SELECT COALESCE(MAX(seq), 0) FROM pages WHERE book_id = ?", Integer.class, bookId);
        for (int i = 1; i <= count; i++) {
            jdbc.update("INSERT INTO pages (book_id, seq, status) VALUES (?, ?, ?)", bookId, maxSeq + i, status);
        }
    }

    /** 책 단위 작업 행 (METADATA, HWP_EXPORT). createdAtOffsetSeconds로 순서를 정한다 */
    public static long insertBookJob(JdbcTemplate jdbc, long bookId, String type, String status, String lastError,
                                     int createdAtOffsetSeconds) {
        jdbc.update("""
                INSERT INTO jobs (type, book_id, status, last_error, created_at)
                VALUES (?, ?, ?, ?, UTC_TIMESTAMP() + INTERVAL ? SECOND)
                """, type, bookId, status, lastError, createdAtOffsetSeconds);
        return jdbc.queryForObject("SELECT MAX(id) FROM jobs WHERE book_id = ?", Long.class, bookId);
    }

    /** 책 상태를 바로 바꾼다 */
    public static void setStatus(JdbcTemplate jdbc, long bookId, String status) {
        jdbc.update("UPDATE books SET status = ? WHERE id = ?", status, bookId);
    }

    /** 1x1 크기 실제 PNG (매직 바이트 확인용) */
    public static byte[] png() {
        return java.util.Base64.getDecoder().decode(
                "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mP8z8BQDwAEhQGAhKmMIQAAAABJRU5ErkJggg==");
    }

    /** JPEG 시작 표시(FF D8 FF)로 시작하는 바이트 */
    public static byte[] jpeg(int size) {
        byte[] bytes = new byte[size];
        bytes[0] = (byte) 0xFF;
        bytes[1] = (byte) 0xD8;
        bytes[2] = (byte) 0xFF;
        bytes[3] = (byte) 0xE0;
        return bytes;
    }
}
