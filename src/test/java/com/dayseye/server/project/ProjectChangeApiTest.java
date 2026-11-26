package com.dayseye.server.project;

import static com.dayseye.server.support.ApiAssertions.assertError;
import static org.assertj.core.api.Assertions.assertThat;

import com.dayseye.server.IntegrationTest;
import com.dayseye.server.support.ApiClient;
import com.dayseye.server.support.TestProjects;
import com.dayseye.server.support.TestProjects.LoggedIn;
import com.dayseye.server.user.domain.UserRole;
import java.net.http.HttpResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.env.Environment;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.JsonNode;

/** PATCH /projects/{projectId} (이름), DELETE /projects/{projectId} (안의 책 전부) */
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
        projectId = TestProjects.create(api, owner, "어린왕자 시리즈");
        path = TestProjects.PROJECTS + "/" + projectId;
    }

    // ── 이름 수정 ──

    @Test
    void 이름을_바꾼다() {
        HttpResponse<String> response = patch("{\"name\":\"어린왕자 시리즈 (2차)\"}", owner);

        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(ApiClient.json(response).get("name").asString()).isEqualTo("어린왕자 시리즈 (2차)");
        assertThat(jdbc.queryForObject("SELECT name FROM projects WHERE id = ?", String.class, projectId))
                .isEqualTo("어린왕자 시리즈 (2차)");
    }

    @Test
    void 정의되지_않은_필드_빈_요청_null_빈_이름은_400() {
        assertField(patch("{\"name\":\"x\",\"bookTitle\":\"y\"}", owner), "bookTitle");
        assertField(patch("{\"status\":\"COMPLETED\"}", owner), "status");
        assertError(patch("{}", owner), 400, "INVALID_INPUT");
        assertField(patch("{\"name\":null}", owner), "name");
        assertField(patch("{\"name\":\"  \"}", owner), "name");
        assertField(patch("{\"name\":\"" + "가".repeat(101) + "\"}", owner), "name");
    }

    @Test
    void 주인만_수정할_수_있고_삭제된_프로젝트는_404() {
        LoggedIn otherProducer = TestProjects.user(api, jdbc, UserRole.PRODUCER);
        LoggedIn admin = TestProjects.user(api, jdbc, UserRole.ADMIN);
        assertError(patch("{\"name\":\"x\"}", otherProducer), 403, "FORBIDDEN");
        assertError(patch("{\"name\":\"x\"}", admin), 403, "FORBIDDEN");

        jdbc.update("UPDATE projects SET deleted_at = UTC_TIMESTAMP() WHERE id = ?", projectId);
        assertError(patch("{\"name\":\"x\"}", owner), 404, "PROJECT_NOT_FOUND");
    }

    // ── 삭제 ──

    @Test
    void 삭제하면_표시만_하고_그_아래_책까지_모든_API에서_없는_것으로_취급한다() {
        long bookId = TestProjects.addBook(api, owner, projectId, "1권");

        assertThat(api.send("DELETE", path, null, owner.accessToken()).statusCode()).isEqualTo(204);

        assertThat(jdbc.queryForObject("SELECT deleted_at FROM projects WHERE id = ?", Object.class, projectId)).isNotNull();
        assertError(api.get(path, owner.accessToken()), 404, "PROJECT_NOT_FOUND");
        assertError(patch("{\"name\":\"x\"}", owner), 404, "PROJECT_NOT_FOUND");
        assertError(api.send("DELETE", path, null, owner.accessToken()), 404, "PROJECT_NOT_FOUND");
        assertError(api.get(path + "/books", owner.accessToken()), 404, "PROJECT_NOT_FOUND");
        assertError(api.get(TestProjects.BOOKS + "/" + bookId, owner.accessToken()), 404, "BOOK_NOT_FOUND");
        JsonNode list = ApiClient.json(api.get(TestProjects.PROJECTS + "?q=" + "어린왕자", owner.accessToken()));
        assertThat(list.get("items").size()).isZero();
    }

    @Test
    void 삭제하면_모든_책의_대기_진행_중_작업과_끝나지_않은_시도_이력을_취소한다() {
        long first = TestProjects.addBook(api, owner, projectId, "1권");
        long second = TestProjects.addBook(api, owner, projectId, "2권");
        long running = TestProjects.insertBookJob(jdbc, first, "METADATA", "RUNNING", null, -20);
        jdbc.update("INSERT INTO job_attempts (job_id, attempt_no, worker_id) VALUES (?, 1, 'worker-1')", running);
        long pending = TestProjects.insertBookJob(jdbc, second, "HWP_EXPORT", "PENDING", null, -15);
        long done = TestProjects.insertBookJob(jdbc, second, "METADATA", "DONE", null, -10);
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
        assertThat(jdbc.queryForObject("SELECT status FROM jobs WHERE id = ?", String.class, pending)).isEqualTo("CANCELED");
        assertThat(jdbc.queryForObject("SELECT status FROM jobs WHERE id = ?", String.class, done)).isEqualTo("DONE");
        assertThat(jdbc.queryForObject("SELECT result FROM job_attempts WHERE job_id = ?", String.class, done)).isEqualTo("SUCCESS");
    }

    @Test
    void 완료된_책이_있으면_주인이_지우면_409_관리자는_지울_수_있다() {
        TestProjects.addBook(api, owner, projectId, "진행 중");
        TestProjects.setStatus(jdbc, TestProjects.addBook(api, owner, projectId, "완료"), "COMPLETED");
        LoggedIn admin = TestProjects.user(api, jdbc, UserRole.ADMIN);

        JsonNode error = assertError(api.send("DELETE", path, null, owner.accessToken()), 409, "INVALID_STATE");
        assertThat(error.get("fields").get(0).get("reason").asString()).isEqualTo("완료된 책이 있는 프로젝트는 관리자만 삭제할 수 있습니다");
        assertThat(api.send("DELETE", path, null, admin.accessToken()).statusCode()).isEqualTo(204);
    }

    @Test
    void 다른_제작_담당자는_지울_수_없다() {
        LoggedIn otherProducer = TestProjects.user(api, jdbc, UserRole.PRODUCER);

        assertError(api.send("DELETE", path, null, otherProducer.accessToken()), 403, "FORBIDDEN");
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
