package com.dayseye.server.book;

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

/** PATCH /books/{bookId}, DELETE /books/{bookId} */
@IntegrationTest
class BookChangeApiTest {

    @Autowired
    Environment environment;
    @Autowired
    JdbcTemplate jdbc;

    ApiClient api;
    LoggedIn owner;
    long projectId;
    long bookId;
    String path;

    @BeforeEach
    void setUp() {
        api = new ApiClient(environment);
        owner = TestProjects.user(api, jdbc, UserRole.PRODUCER);
        projectId = TestProjects.create(api, owner, "어린왕자 시리즈");
        bookId = TestProjects.addBook(api, owner, projectId, Map.of("title", "어린 왕자",
                "author", "앙투안", "publisher", "열린책들", "isbn", "9788932917245")).get("id").asLong();
        path = TestProjects.BOOKS + "/" + bookId;
    }

    // ── 수정 ──

    @Test
    void 보낸_필드만_바뀌고_null을_보내면_지운다() {
        HttpResponse<String> response = patch("{\"author\":\"생텍쥐페리\",\"isbn\":null}", owner);

        assertThat(response.statusCode()).isEqualTo(200);
        JsonNode book = ApiClient.json(response);
        assertThat(book.get("author").asString()).isEqualTo("생텍쥐페리");
        assertThat(book.get("isbn").isNull()).isTrue();
        assertThat(book.get("publisher").asString()).isEqualTo("열린책들");
        assertThat(book.get("title").asString()).isEqualTo("어린 왕자");
        assertThat(book.get("projectName").asString()).isEqualTo("어린왕자 시리즈");
        assertThat(jdbc.queryForObject("SELECT isbn FROM books WHERE id = ?", String.class, bookId)).isNull();
    }

    @Test
    void 출판_연도를_넣고_지울_수_있다() {
        JsonNode set = ApiClient.json(patch("{\"publishYear\":2015}", owner));
        JsonNode cleared = ApiClient.json(patch("{\"publishYear\":null}", owner));

        assertThat(set.get("publishYear").asInt()).isEqualTo(2015);
        assertThat(cleared.get("publishYear").isNull()).isTrue();
        assertThat(cleared.get("author").asString()).isEqualTo("앙투안");
        assertThat(jdbc.queryForObject("SELECT publish_year FROM books WHERE id = ?", Integer.class, bookId)).isNull();
    }

    @Test
    void status를_보내면_400이고_상태는_그대로다() {
        JsonNode error = assertError(patch("{\"status\":\"COMPLETED\",\"title\":\"새 제목\"}", owner), 400, "INVALID_INPUT");

        assertThat(error.get("fields").get(0).get("field").asString()).isEqualTo("status");
        assertThat(error.get("fields").get(0).get("reason").asString()).isEqualTo("상태는 수정할 수 없습니다. 단계별 API를 사용하세요");
        assertThat(jdbc.queryForMap("SELECT status, title FROM books WHERE id = ?", bookId))
                .containsEntry("status", "CAPTURING").containsEntry("title", "어린 왕자");
    }

    @Test
    void 정의되지_않은_필드_빈_요청_필수값_null_잘못된_형식은_400() {
        assertField(patch("{\"projectId\":1}", owner), "projectId");
        assertField(patch("{\"bookTitle\":\"x\"}", owner), "bookTitle");
        assertError(patch("{}", owner), 400, "INVALID_INPUT");
        assertField(patch("{\"title\":null}", owner), "title");
        assertField(patch("{\"title\":\"  \"}", owner), "title");
        assertField(patch("{\"isbn\":\"12345\"}", owner), "isbn");
        assertField(patch("{\"title\":5}", owner), "title");
        assertField(patch("{\"publishYear\":2101}", owner), "publishYear");
        assertField(patch("{\"publishYear\":\"2015\"}", owner), "publishYear");
        assertField(patch("{\"publishYear\":2015.5}", owner), "publishYear");
        assertField(patch("{\"author\":\"" + "가".repeat(256) + "\"}", owner), "author");
    }

    @Test
    void 주인만_수정할_수_있다() {
        LoggedIn otherProducer = TestProjects.user(api, jdbc, UserRole.PRODUCER);
        LoggedIn admin = TestProjects.user(api, jdbc, UserRole.ADMIN);

        assertError(patch("{\"title\":\"x\"}", otherProducer), 403, "FORBIDDEN");
        assertError(patch("{\"title\":\"x\"}", admin), 403, "FORBIDDEN");
    }

    @Test
    void 완료된_책은_409_INVALID_STATE() {
        TestProjects.setStatus(jdbc, bookId, "COMPLETED");

        assertError(patch("{\"title\":\"x\"}", owner), 409, "INVALID_STATE");
    }

    @Test
    void 삭제된_책이나_삭제된_프로젝트의_책은_수정할_수_없다() {
        jdbc.update("UPDATE projects SET deleted_at = UTC_TIMESTAMP() WHERE id = ?", projectId);

        assertError(patch("{\"title\":\"x\"}", owner), 404, "BOOK_NOT_FOUND");
        assertError(api.get(path, owner.accessToken()), 404, "BOOK_NOT_FOUND");
    }

    // ── 삭제 ──

    @Test
    void 삭제하면_표시만_하고_이후_모든_API에서_없는_것으로_취급하지만_프로젝트는_남는다() {
        long other = TestProjects.addBook(api, owner, projectId, "2권");

        assertThat(api.send("DELETE", path, null, owner.accessToken()).statusCode()).isEqualTo(204);

        assertThat(jdbc.queryForObject("SELECT deleted_at FROM books WHERE id = ?", Object.class, bookId)).isNotNull();
        assertError(api.get(path, owner.accessToken()), 404, "BOOK_NOT_FOUND");
        assertError(patch("{\"title\":\"x\"}", owner), 404, "BOOK_NOT_FOUND");
        assertError(api.send("DELETE", path, null, owner.accessToken()), 404, "BOOK_NOT_FOUND");
        JsonNode project = ApiClient.json(api.get(TestProjects.PROJECTS + "/" + projectId, owner.accessToken()));
        assertThat(project.get("bookCount").asInt()).isOne();
        assertThat(project.get("books").get(0).get("id").asLong()).isEqualTo(other);
    }

    @Test
    void 삭제하면_이_책의_대기_진행_중_작업만_취소한다() {
        long running = TestProjects.insertBookJob(jdbc, bookId, "METADATA", "RUNNING", null, -20);
        jdbc.update("INSERT INTO job_attempts (job_id, attempt_no, worker_id) VALUES (?, 1, 'worker-1')", running);
        long done = TestProjects.insertBookJob(jdbc, bookId, "HWP_EXPORT", "DONE", null, -10);
        long otherBook = TestProjects.addBook(api, owner, projectId, "2권");
        long otherJob = TestProjects.insertBookJob(jdbc, otherBook, "METADATA", "PENDING", null, -5);

        assertThat(api.send("DELETE", path, null, owner.accessToken()).statusCode()).isEqualTo(204);

        assertThat(jdbc.queryForMap("SELECT status, finished_at, active_key FROM jobs WHERE id = ?", running))
                .containsEntry("status", "CANCELED").containsEntry("active_key", null)
                .extractingByKey("finished_at").isNotNull();
        assertThat(jdbc.queryForMap("SELECT result, finished_at FROM job_attempts WHERE job_id = ?", running))
                .containsEntry("result", "CANCELED").extractingByKey("finished_at").isNotNull();
        assertThat(jdbc.queryForObject("SELECT status FROM jobs WHERE id = ?", String.class, done)).isEqualTo("DONE");
        assertThat(jdbc.queryForObject("SELECT status FROM jobs WHERE id = ?", String.class, otherJob)).isEqualTo("PENDING");
    }

    @Test
    void 완료된_도서는_주인이_지우면_409_관리자는_지울_수_있다() {
        TestProjects.setStatus(jdbc, bookId, "COMPLETED");
        LoggedIn admin = TestProjects.user(api, jdbc, UserRole.ADMIN);

        JsonNode error = assertError(api.send("DELETE", path, null, owner.accessToken()), 409, "INVALID_STATE");
        assertThat(error.get("fields").get(0).get("reason").asString()).isEqualTo("완료된 도서는 관리자만 삭제할 수 있습니다");
        assertThat(api.send("DELETE", path, null, admin.accessToken()).statusCode()).isEqualTo(204);
    }

    @Test
    void 다른_제작_담당자는_지울_수_없다() {
        LoggedIn otherProducer = TestProjects.user(api, jdbc, UserRole.PRODUCER);

        assertError(api.send("DELETE", path, null, otherProducer.accessToken()), 403, "FORBIDDEN");
        assertThat(jdbc.queryForObject("SELECT deleted_at FROM books WHERE id = ?", Object.class, bookId)).isNull();
    }

    private HttpResponse<String> patch(String json, LoggedIn user) {
        return api.send("PATCH", path, json, user.accessToken());
    }

    private static void assertField(HttpResponse<String> response, String field) {
        JsonNode error = assertError(response, 400, "INVALID_INPUT");
        assertThat(error.get("fields").get(0).get("field").asString()).isEqualTo(field);
    }
}
