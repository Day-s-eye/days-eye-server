package com.dayseye.server.project;

import static com.dayseye.server.support.ApiAssertions.assertError;
import static org.assertj.core.api.Assertions.assertThat;

import com.dayseye.server.IntegrationTest;
import com.dayseye.server.support.ApiClient;
import com.dayseye.server.support.TestAccounts;
import com.dayseye.server.support.TestProjects;
import com.dayseye.server.support.TestProjects.LoggedIn;
import com.dayseye.server.user.domain.UserRole;
import java.net.http.HttpResponse;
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

/** POST /projects, GET /projects, GET /projects/{projectId} */
@IntegrationTest
class ProjectApiTest {

    private static final String PROJECTS = TestProjects.PROJECTS;

    @Autowired
    Environment environment;
    @Autowired
    JdbcTemplate jdbc;

    ApiClient api;
    LoggedIn producer;

    @BeforeEach
    void setUp() {
        api = new ApiClient(environment);
        producer = TestProjects.user(api, jdbc, UserRole.PRODUCER);
    }

    // ── 생성 ──

    @Test
    void 만들면_촬영_중으로_시작하고_만든_사람이_주인이다() {
        JsonNode project = TestProjects.create(api, producer, Map.of("name", "어린왕자 1차", "bookTitle", "어린 왕자",
                "author", "앙투안 드 생텍쥐페리", "publisher", "열린책들", "isbn", "9788932917245"));

        assertThat(project.get("status").asString()).isEqualTo("CAPTURING");
        assertThat(project.get("owner").get("id").asLong()).isEqualTo(producer.userId());
        assertThat(project.get("owner").get("name").asString()).isEqualTo("홍길동");
        assertThat(project.get("isbn").asString()).isEqualTo("9788932917245");
        assertThat(project.get("coverUrl").isNull()).isTrue();
        assertThat(project.get("progress").toString()).isEqualTo("{\"totalPages\":0,\"verifiedPages\":0,\"percent\":0}");
        assertThat(project.get("pageCounts").propertyNames()).containsExactly(
                "UPLOADED", "OCR_DONE", "PROOF_DONE", "VERIFIED", "RETAKE_REQUESTED", "CORRECTION_PENDING");
        for (String nullField : List.of("currentJob", "latestMetadataVersion", "latestBookFile", "finalApprovedBy", "finalApprovedAt")) {
            assertThat(project.get(nullField).isNull()).as(nullField).isTrue();
        }
        assertThat(project.get("createdAt").asString()).endsWith("+09:00");
        assertThat(jdbc.queryForObject("SELECT status FROM projects WHERE id = ?", String.class, project.get("id").asLong()))
                .isEqualTo("CAPTURING");
    }

    @Test
    void 제작_담당자만_만들_수_있다() {
        String body = ApiClient.body(Map.of("name", "n", "bookTitle", "b"));
        LoggedIn reviewer = TestProjects.user(api, jdbc, UserRole.FINAL_REVIEWER);
        LoggedIn admin = TestProjects.user(api, jdbc, UserRole.ADMIN);
        String pending = TestAccounts.loginOk(api, TestAccounts.signUp(api)).get("accessToken").asString();

        assertError(api.send("POST", PROJECTS, body, reviewer.accessToken()), 403, "FORBIDDEN");
        assertError(api.send("POST", PROJECTS, body, admin.accessToken()), 403, "FORBIDDEN");
        assertError(api.send("POST", PROJECTS, body, pending), 403, "NOT_APPROVED");
        assertError(api.send("POST", PROJECTS, body, null), 401, "UNAUTHORIZED");
    }

    @Test
    void 입력_규칙에_맞지_않으면_400과_항목별_사유() {
        Map<String, Object> body = new HashMap<>();
        body.put("name", " ");
        body.put("isbn", "978-89-329");

        JsonNode error = assertError(api.send("POST", PROJECTS, ApiClient.body(body), producer.accessToken()), 400, "INVALID_INPUT");

        assertThat(fieldNames(error)).containsExactlyInAnyOrder("name", "bookTitle", "isbn");
    }

    // ── 상세 ──

    @Test
    void 상세는_주인_관장_관리자만_볼_수_있다() {
        long projectId = TestProjects.create(api, producer, "상세권한");
        LoggedIn otherProducer = TestProjects.user(api, jdbc, UserRole.PRODUCER);
        LoggedIn reviewer = TestProjects.user(api, jdbc, UserRole.FINAL_REVIEWER);
        LoggedIn admin = TestProjects.user(api, jdbc, UserRole.ADMIN);

        assertThat(api.get(PROJECTS + "/" + projectId, producer.accessToken()).statusCode()).isEqualTo(200);
        assertThat(api.get(PROJECTS + "/" + projectId, reviewer.accessToken()).statusCode()).isEqualTo(200);
        assertThat(api.get(PROJECTS + "/" + projectId, admin.accessToken()).statusCode()).isEqualTo(200);
        assertError(api.get(PROJECTS + "/" + projectId, otherProducer.accessToken()), 403, "FORBIDDEN");
    }

    @Test
    void 없거나_삭제된_프로젝트는_404() {
        long projectId = TestProjects.create(api, producer, "삭제됨");
        jdbc.update("UPDATE projects SET deleted_at = UTC_TIMESTAMP() WHERE id = ?", projectId);

        assertError(api.get(PROJECTS + "/" + projectId, producer.accessToken()), 404, "PROJECT_NOT_FOUND");
        assertError(api.get(PROJECTS + "/99999999", producer.accessToken()), 404, "PROJECT_NOT_FOUND");
    }

    @Test
    void 페이지_상태별_개수와_진행률을_계산한다() {
        long projectId = TestProjects.create(api, producer, "진행률");
        TestProjects.insertPages(jdbc, projectId, "VERIFIED", 1);
        TestProjects.insertPages(jdbc, projectId, "PROOF_DONE", 1);
        TestProjects.insertPages(jdbc, projectId, "UPLOADED", 1);

        JsonNode project = ApiClient.json(api.get(PROJECTS + "/" + projectId, producer.accessToken()));

        assertThat(project.get("progress").get("totalPages").asInt()).isEqualTo(3);
        assertThat(project.get("progress").get("verifiedPages").asInt()).isEqualTo(1);
        assertThat(project.get("progress").get("percent").asInt()).isEqualTo(33);
        assertThat(project.get("pageCounts").get("PROOF_DONE").asInt()).isEqualTo(1);
        assertThat(project.get("pageCounts").get("CORRECTION_PENDING").asInt()).isZero();
    }

    @Test
    void currentJob은_가장_최근_책_작업이_대기_진행_실패일_때만_보여준다() {
        long projectId = TestProjects.create(api, producer, "작업");
        String path = PROJECTS + "/" + projectId;

        TestProjects.insertBookJob(jdbc, projectId, "METADATA", "DONE", null, -30);
        assertThat(ApiClient.json(api.get(path, producer.accessToken())).get("currentJob").isNull()).isTrue();

        TestProjects.insertBookJob(jdbc, projectId, "HWP_EXPORT", "FAILED", "변환기 오류", -20);
        JsonNode failed = ApiClient.json(api.get(path, producer.accessToken())).get("currentJob");
        assertThat(failed.toString()).isEqualTo("{\"type\":\"HWP_EXPORT\",\"status\":\"FAILED\",\"lastError\":\"변환기 오류\"}");

        TestProjects.insertBookJob(jdbc, projectId, "HWP_EXPORT", "RUNNING", "예전 실패 사유", -10);
        JsonNode running = ApiClient.json(api.get(path, producer.accessToken())).get("currentJob");
        assertThat(running.get("status").asString()).isEqualTo("RUNNING");
        assertThat(running.get("lastError").isNull()).isTrue();

        TestProjects.insertBookJob(jdbc, projectId, "METADATA", "CANCELED", null, 0);
        assertThat(ApiClient.json(api.get(path, producer.accessToken())).get("currentJob").isNull()).isTrue();
    }

    @Test
    void 최신_메타데이터_버전과_완성_파일과_최종_승인자를_보여준다() {
        long projectId = TestProjects.create(api, producer, "완성");
        LoggedIn reviewer = TestProjects.user(api, jdbc, UserRole.FINAL_REVIEWER);
        for (int version = 1; version <= 2; version++) {
            jdbc.update("INSERT INTO metadata_versions (project_id, version, source, s3_key) VALUES (?, ?, 'RULE', ?)",
                    projectId, version, "projects/" + projectId + "/metadata/v" + version + ".json");
        }
        long metadataId = jdbc.queryForObject("SELECT MAX(id) FROM metadata_versions WHERE project_id = ?", Long.class, projectId);
        jdbc.update("""
                INSERT INTO book_files (project_id, version, metadata_version_id, format, s3_key, created_at)
                VALUES (?, 1, ?, 'HWPX', 'k', '2026-11-17 01:00:00')
                """, projectId, metadataId);
        jdbc.update("""
                UPDATE projects SET status = 'COMPLETED', final_approved_by = ?, final_approved_at = '2026-11-17 02:00:00'
                WHERE id = ?
                """, reviewer.userId(), projectId);

        JsonNode project = ApiClient.json(api.get(PROJECTS + "/" + projectId, producer.accessToken()));

        assertThat(project.get("latestMetadataVersion").asInt()).isEqualTo(2);
        assertThat(project.get("latestBookFile").toString())
                .isEqualTo("{\"version\":1,\"format\":\"HWPX\",\"createdAt\":\"2026-11-17T10:00:00+09:00\"}");
        assertThat(project.get("finalApprovedBy").get("id").asLong()).isEqualTo(reviewer.userId());
        assertThat(project.get("finalApprovedAt").asString()).isEqualTo("2026-11-17T11:00:00+09:00");
        assertThat(project.get("status").asString()).isEqualTo("COMPLETED");
    }

    // ── 목록 ──

    @Test
    void 제작_담당자는_자기_것만_관장과_관리자는_전체를_본다() {
        String marker = TestAccounts.newLoginId();
        LoggedIn other = TestProjects.user(api, jdbc, UserRole.PRODUCER);
        TestProjects.create(api, producer, marker + " A1");
        TestProjects.create(api, producer, marker + " A2");
        TestProjects.create(api, other, marker + " B1");
        LoggedIn reviewer = TestProjects.user(api, jdbc, UserRole.FINAL_REVIEWER);
        LoggedIn admin = TestProjects.user(api, jdbc, UserRole.ADMIN);

        assertThat(list("?q=" + marker, producer).get("totalCount").asLong()).isEqualTo(2);
        assertThat(list("?q=" + marker, other).get("totalCount").asLong()).isEqualTo(1);
        assertThat(list("?q=" + marker, reviewer).get("totalCount").asLong()).isEqualTo(3);
        assertThat(list("?q=" + marker, admin).get("totalCount").asLong()).isEqualTo(3);
    }

    @Test
    void 검색은_프로젝트명_도서명_저자에서_대소문자_없이_부분_일치하고_특수문자는_글자_그대로() {
        String marker = TestAccounts.newLoginId();
        TestProjects.create(api, producer, Map.of("name", "name-" + marker, "bookTitle", "x"));
        TestProjects.create(api, producer, Map.of("name", "y", "bookTitle", "title-" + marker));
        TestProjects.create(api, producer, Map.of("name", "z", "bookTitle", "z", "author", "author-" + marker.toUpperCase()));
        TestProjects.create(api, producer, Map.of("name", "100%_" + marker, "bookTitle", "p"));

        assertThat(list("?q=" + marker, producer).get("totalCount").asLong()).isEqualTo(4);
        assertThat(list("?q=" + "%25_" + marker, producer).get("totalCount").asLong()).isEqualTo(1);
        assertThat(list("?q=" + "nothing-" + marker, producer).get("items").size()).isZero();
    }

    @Test
    void 상태로_거르고_정렬하고_페이지를_나눈다() {
        String marker = TestAccounts.newLoginId();
        long b = TestProjects.create(api, producer, marker + " b");
        TestProjects.create(api, producer, marker + " a");
        TestProjects.create(api, producer, marker + " c");
        TestProjects.setStatus(jdbc, b, "COMPLETED");

        JsonNode first = list("?q=" + marker + "&sort=name&order=asc&size=2&page=0", producer);
        assertThat(names(first)).containsExactly(marker + " a", marker + " b");
        assertThat(first.get("totalCount").asLong()).isEqualTo(3);
        assertThat(first.get("page").asInt()).isZero();
        assertThat(first.get("size").asInt()).isEqualTo(2);
        assertThat(names(list("?q=" + marker + "&sort=name&order=asc&size=2&page=1", producer))).containsExactly(marker + " c");
        assertThat(names(list("?q=" + marker + "&sort=name&order=desc", producer)))
                .containsExactly(marker + " c", marker + " b", marker + " a");
        assertThat(names(list("?q=" + marker + "&status=COMPLETED", producer))).containsExactly(marker + " b");
    }

    @Test
    void 목록_항목에_진행률과_주인이_나오고_삭제된_것은_빠진다() {
        String marker = TestAccounts.newLoginId();
        long kept = TestProjects.create(api, producer, marker + " 남김");
        long deleted = TestProjects.create(api, producer, marker + " 삭제");
        TestProjects.insertPages(jdbc, kept, "VERIFIED", 1);
        TestProjects.insertPages(jdbc, kept, "UPLOADED", 3);
        jdbc.update("UPDATE projects SET deleted_at = UTC_TIMESTAMP() WHERE id = ?", deleted);

        JsonNode page = list("?q=" + marker, producer);

        assertThat(page.get("items").size()).isOne();
        JsonNode item = page.get("items").get(0);
        assertThat(item.get("id").asLong()).isEqualTo(kept);
        assertThat(item.get("progress").get("percent").asInt()).isEqualTo(25);
        assertThat(item.get("owner").get("id").asLong()).isEqualTo(producer.userId());
        assertThat(item.propertyNames()).containsExactlyInAnyOrder("id", "name", "bookTitle", "author", "publisher",
                "coverUrl", "status", "progress", "owner", "createdAt", "updatedAt");
    }

    @Test
    void 목록_파라미터가_잘못되면_400과_항목_이름() {
        assertThat(fieldNames(assertError(api.get(PROJECTS + "?sort=title", producer.accessToken()), 400, "INVALID_INPUT")))
                .containsExactly("sort");
        assertThat(fieldNames(assertError(api.get(PROJECTS + "?size=0", producer.accessToken()), 400, "INVALID_INPUT")))
                .containsExactly("size");
        assertThat(fieldNames(assertError(api.get(PROJECTS + "?status=DONE", producer.accessToken()), 400, "INVALID_INPUT")))
                .containsExactly("status");
    }

    private JsonNode list(String query, LoggedIn user) {
        HttpResponse<String> response = api.get(PROJECTS + query, user.accessToken());
        assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
        return ApiClient.json(response);
    }

    private static List<String> names(JsonNode page) {
        List<String> names = new ArrayList<>();
        page.get("items").forEach(item -> names.add(item.get("name").asString()));
        return names;
    }

    private static List<String> fieldNames(JsonNode error) {
        List<String> fields = new ArrayList<>();
        error.get("fields").forEach(f -> fields.add(f.get("field").asString()));
        return fields;
    }
}
