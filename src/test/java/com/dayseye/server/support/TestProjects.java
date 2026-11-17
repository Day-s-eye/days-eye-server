package com.dayseye.server.support;

import static org.assertj.core.api.Assertions.assertThat;

import com.dayseye.server.support.TestAccounts.Account;
import com.dayseye.server.user.domain.UserRole;
import java.net.http.HttpResponse;
import java.util.Map;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.JsonNode;

/**
 * 프로젝트 테스트 도우미: 역할별 로그인 사용자 만들기, 프로젝트 만들기,
 * 아직 API가 없는 페이지·작업·메타데이터·완성 파일 행을 DB에 바로 넣기 (5~6단계 전).
 */
public final class TestProjects {

    public static final String PROJECTS = "/api/v1/projects";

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

    public static long create(ApiClient api, LoggedIn owner, String name) {
        return create(api, owner, Map.of("name", name, "bookTitle", name + " 도서")).get("id").asLong();
    }

    /** 페이지 행을 상태별로 넣는다 (사진 없이. 업로드 API는 5단계) */
    public static void insertPages(JdbcTemplate jdbc, long projectId, String status, int count) {
        Integer maxSeq = jdbc.queryForObject("SELECT COALESCE(MAX(seq), 0) FROM pages WHERE project_id = ?", Integer.class, projectId);
        for (int i = 1; i <= count; i++) {
            jdbc.update("INSERT INTO pages (project_id, seq, status) VALUES (?, ?, ?)", projectId, maxSeq + i, status);
        }
    }

    /** 책 단위 작업 행 (METADATA, HWP_EXPORT). createdAtOffsetSeconds로 순서를 정한다 */
    public static long insertBookJob(JdbcTemplate jdbc, long projectId, String type, String status, String lastError,
                                     int createdAtOffsetSeconds) {
        jdbc.update("""
                INSERT INTO jobs (type, project_id, status, last_error, created_at)
                VALUES (?, ?, ?, ?, UTC_TIMESTAMP() + INTERVAL ? SECOND)
                """, type, projectId, status, lastError, createdAtOffsetSeconds);
        return jdbc.queryForObject("SELECT MAX(id) FROM jobs WHERE project_id = ?", Long.class, projectId);
    }

    public static void setStatus(JdbcTemplate jdbc, long projectId, String status) {
        jdbc.update("UPDATE projects SET status = ? WHERE id = ?", status, projectId);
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
