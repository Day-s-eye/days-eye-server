package com.dayseye.server.project;

import static com.dayseye.server.support.ApiAssertions.assertError;
import static org.assertj.core.api.Assertions.assertThat;

import com.dayseye.server.IntegrationTest;
import com.dayseye.server.support.ApiClient;
import com.dayseye.server.support.TestProjects;
import com.dayseye.server.support.TestProjects.LoggedIn;
import com.dayseye.server.user.domain.UserRole;
import java.net.http.HttpResponse;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.env.Environment;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.JsonNode;

/** PATCH /projects/{projectId}, DELETE /projects/{projectId} */
@IntegrationTest
class ProjectChangeApiTest {

    @Autowired
    Environment environment;
    @Autowired
    JdbcTemplate jdbc;

    ApiClient api;
    LoggedIn owner;
    long projectId;
    String path;

    @BeforeEach
    void setUp() {
        api = new ApiClient(environment);
        owner = TestProjects.user(api, jdbc, UserRole.PRODUCER);
        projectId = TestProjects.create(api, owner, Map.of("name", "어린왕자 1차", "bookTitle", "어린 왕자",
                "author", "앙투안", "publisher", "열린책들", "isbn", "9788932917245")).get("id").asLong();
        path = TestProjects.PROJECTS + "/" + projectId;
    }

    // ── 수정 ──

    @Test
    void 보낸_필드만_바뀌고_null을_보내면_지운다() {
        HttpResponse<String> response = patch("{\"author\":\"생텍쥐페리\",\"isbn\":null}", owner);

        assertThat(response.statusCode()).isEqualTo(200);
        JsonNode project = ApiClient.json(response);
        assertThat(project.get("author").asString()).isEqualTo("생텍쥐페리");
        assertThat(project.get("isbn").isNull()).isTrue();
        assertThat(project.get("publisher").asString()).isEqualTo("열린책들");
        assertThat(project.get("name").asString()).isEqualTo("어린왕자 1차");
        assertThat(jdbc.queryForObject("SELECT isbn FROM projects WHERE id = ?", String.class, projectId)).isNull();
    }

    @Test
    void status를_보내면_400이고_상태는_그대로다() {
        JsonNode error = assertError(patch("{\"status\":\"COMPLETED\",\"name\":\"새 이름\"}", owner), 400, "INVALID_INPUT");

        assertThat(error.get("fields").get(0).get("field").asString()).isEqualTo("status");
        assertThat(error.get("fields").get(0).get("reason").asString()).isEqualTo("상태는 수정할 수 없습니다. 단계별 API를 사용하세요");
        assertThat(jdbc.queryForMap("SELECT status, name FROM projects WHERE id = ?", projectId))
                .containsEntry("status", "CAPTURING").containsEntry("name", "어린왕자 1차");
    }

    @Test
    void 정의되지_않은_필드_빈_요청_필수값_null_잘못된_형식은_400() {
        assertField(patch("{\"ownerId\":1}", owner), "ownerId");
        assertError(patch("{}", owner), 400, "INVALID_INPUT");
        assertField(patch("{\"name\":null}", owner), "name");
        assertField(patch("{\"bookTitle\":\"  \"}", owner), "bookTitle");
        assertField(patch("{\"isbn\":\"12345\"}", owner), "isbn");
        assertField(patch("{\"name\":5}", owner), "name");
        assertField(patch("{\"author\":\"" + "가".repeat(256) + "\"}", owner), "author");
    }

    @Test
    void 주인만_수정할_수_있다() {
        LoggedIn otherProducer = TestProjects.user(api, jdbc, UserRole.PRODUCER);
        LoggedIn admin = TestProjects.user(api, jdbc, UserRole.ADMIN);

        assertError(patch("{\"name\":\"x\"}", otherProducer), 403, "FORBIDDEN");
        assertError(patch("{\"name\":\"x\"}", admin), 403, "FORBIDDEN");
    }

    @Test
    void 완료된_프로젝트는_409_INVALID_STATE() {
        TestProjects.setStatus(jdbc, projectId, "COMPLETED");

        assertError(patch("{\"name\":\"x\"}", owner), 409, "INVALID_STATE");
    }

    @Test
    void 삭제된_프로젝트는_수정할_수_없다() {
        jdbc.update("UPDATE projects SET deleted_at = UTC_TIMESTAMP() WHERE id = ?", projectId);

        assertError(patch("{\"name\":\"x\"}", owner), 404, "PROJECT_NOT_FOUND");
    }

    // ── 삭제 ──

    @Test
    void 삭제하면_표시만_하고_이후_모든_API에서_없는_것으로_취급한다() {
        assertThat(api.send("DELETE", path, null, owner.accessToken()).statusCode()).isEqualTo(204);

        assertThat(jdbc.queryForObject("SELECT deleted_at FROM projects WHERE id = ?", Object.class, projectId)).isNotNull();
        assertError(api.get(path, owner.accessToken()), 404, "PROJECT_NOT_FOUND");
        assertError(patch("{\"name\":\"x\"}", owner), 404, "PROJECT_NOT_FOUND");
        assertError(api.send("DELETE", path, null, owner.accessToken()), 404, "PROJECT_NOT_FOUND");
        JsonNode list = ApiClient.json(api.get(TestProjects.PROJECTS + "?q=" + "어린왕자", owner.accessToken()));
        assertThat(list.get("items").size()).isZero();
    }

    @Test
    void 삭제하면_대기_진행_중_작업과_끝나지_않은_시도_이력을_취소한다() {
        long running = TestProjects.insertBookJob(jdbc, projectId, "METADATA", "RUNNING", null, -20);
        jdbc.update("INSERT INTO job_attempts (job_id, attempt_no, worker_id) VALUES (?, 1, 'worker-1')", running);
        long done = TestProjects.insertBookJob(jdbc, projectId, "HWP_EXPORT", "DONE", null, -10);
        jdbc.update("""
                INSERT INTO job_attempts (job_id, attempt_no, worker_id, finished_at, result)
                VALUES (?, 1, 'worker-2', UTC_TIMESTAMP(), 'SUCCESS')
                """, done);

        assertThat(api.send("DELETE", path, null, owner.accessToken()).statusCode()).isEqualTo(204);

        assertThat(jdbc.queryForMap("SELECT status, finished_at, active_key FROM jobs WHERE id = ?", running))
                .containsEntry("status", "CANCELED").containsEntry("active_key", null)
                .extractingByKey("finished_at").isNotNull();
        assertThat(jdbc.queryForMap("SELECT result, finished_at FROM job_attempts WHERE job_id = ?", running))
                .containsEntry("result", "CANCELED").extractingByKey("finished_at").isNotNull();
        assertThat(jdbc.queryForObject("SELECT status FROM jobs WHERE id = ?", String.class, done)).isEqualTo("DONE");
        assertThat(jdbc.queryForObject("SELECT result FROM job_attempts WHERE job_id = ?", String.class, done)).isEqualTo("SUCCESS");
    }

    @Test
    void 완료된_도서는_주인이_지우면_409_관리자는_지울_수_있다() {
        TestProjects.setStatus(jdbc, projectId, "COMPLETED");
        LoggedIn admin = TestProjects.user(api, jdbc, UserRole.ADMIN);

        JsonNode error = assertError(api.send("DELETE", path, null, owner.accessToken()), 409, "INVALID_STATE");
        assertThat(error.get("fields").get(0).get("reason").asString()).isEqualTo("완료된 도서는 관리자만 삭제할 수 있습니다");
        assertThat(api.send("DELETE", path, null, admin.accessToken()).statusCode()).isEqualTo(204);
    }

    @Test
    void 다른_제작_담당자와_관장은_지울_수_없다() {
        LoggedIn otherProducer = TestProjects.user(api, jdbc, UserRole.PRODUCER);
        LoggedIn reviewer = TestProjects.user(api, jdbc, UserRole.FINAL_REVIEWER);

        assertError(api.send("DELETE", path, null, otherProducer.accessToken()), 403, "FORBIDDEN");
        assertError(api.send("DELETE", path, null, reviewer.accessToken()), 403, "FORBIDDEN");
        assertThat(jdbc.queryForObject("SELECT deleted_at FROM projects WHERE id = ?", Object.class, projectId)).isNull();
    }

    private HttpResponse<String> patch(String json, LoggedIn user) {
        return api.send("PATCH", path, json, user.accessToken());
    }

    private static void assertField(HttpResponse<String> response, String field) {
        JsonNode error = assertError(response, 400, "INVALID_INPUT");
        assertThat(error.get("fields").get(0).get("field").asString()).isEqualTo(field);
    }
}
