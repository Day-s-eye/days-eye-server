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
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.env.Environment;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.JsonNode;

/** POST /projects, GET /projects, GET /projects/{projectId} (프로젝트 = 여러 권의 묶음) */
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
    void 만들면_책_없이_시작하고_만든_사람이_주인이다() {
        JsonNode project = TestProjects.create(api, producer, Map.of("name", "어린왕자 시리즈"));

        assertThat(project.get("name").asString()).isEqualTo("어린왕자 시리즈");
        assertThat(project.get("owner").get("id").asLong()).isEqualTo(producer.userId());
        assertThat(project.get("owner").get("name").asString()).isEqualTo("홍길동");
        assertThat(project.get("bookCount").asInt()).isZero();
        assertThat(project.get("completedBookCount").asInt()).isZero();
        assertThat(project.get("books")).isEmpty();
        assertThat(project.get("createdAt").asString()).endsWith("+09:00");
        assertThat(project.propertyNames()).containsExactlyInAnyOrder("id", "name", "bookCount", "completedBookCount", "owner",
                "createdAt", "updatedAt", "books");
    }

    @Test
    void 제작_담당자만_만들_수_있다() {
        String body = ApiClient.body(Map.of("name", "n"));
        LoggedIn admin = TestProjects.user(api, jdbc, UserRole.ADMIN);
        String pending = TestAccounts.loginOk(api, TestAccounts.signUp(api)).get("accessToken").asString();

        assertError(api.send("POST", PROJECTS, body, admin.accessToken()), 403, "FORBIDDEN");
        assertError(api.send("POST", PROJECTS, body, pending), 403, "NOT_APPROVED");
        assertError(api.send("POST", PROJECTS, body, null), 401, "UNAUTHORIZED");
    }

    @Test
    void 이름이_비었거나_너무_길면_400() {
        assertThat(fieldNames(assertError(api.send("POST", PROJECTS, ApiClient.body(Map.of("name", " ")), producer.accessToken()),
                400, "INVALID_INPUT"))).containsExactly("name");
        assertThat(fieldNames(assertError(api.send("POST", PROJECTS, ApiClient.body(Map.of("name", "가".repeat(101))),
                producer.accessToken()), 400, "INVALID_INPUT"))).containsExactly("name");
    }

    // ── 상세 ──

    @Test
    void 상세는_주인과_관리자만_볼_수_있고_책_목록을_권별_상태와_함께_준다() {
        long projectId = TestProjects.create(api, producer, "상세");
        long first = TestProjects.addBook(api, producer, projectId, "1권");
        long second = TestProjects.addBook(api, producer, projectId, "2권");
        long deleted = TestProjects.addBook(api, producer, projectId, "지운 책");
        TestProjects.setStatus(jdbc, second, "COMPLETED");
        TestProjects.insertPages(jdbc, first, "VERIFIED", 1);
        TestProjects.insertPages(jdbc, first, "UPLOADED", 1);
        jdbc.update("UPDATE books SET deleted_at = UTC_TIMESTAMP() WHERE id = ?", deleted);
        LoggedIn otherProducer = TestProjects.user(api, jdbc, UserRole.PRODUCER);
        LoggedIn admin = TestProjects.user(api, jdbc, UserRole.ADMIN);

        JsonNode project = ApiClient.json(api.get(PROJECTS + "/" + projectId, producer.accessToken()));

        assertThat(project.get("bookCount").asInt()).isEqualTo(2);
        assertThat(project.get("completedBookCount").asInt()).isEqualTo(1);
        JsonNode books = project.get("books");
        assertThat(books).hasSize(2);
        assertThat(books.get(0).get("id").asLong()).isEqualTo(first);
        assertThat(books.get(0).get("title").asString()).isEqualTo("1권");
        assertThat(books.get(0).get("status").asString()).isEqualTo("CAPTURING");
        assertThat(books.get(0).get("progress").get("percent").asInt()).isEqualTo(50);
        assertThat(books.get(1).get("status").asString()).isEqualTo("COMPLETED");
        assertThat(books.get(0).propertyNames()).containsExactlyInAnyOrder("id", "projectId", "title", "author", "publisher", "publishYear",
                "coverUrl", "status", "progress", "createdAt", "updatedAt");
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

    // ── 목록 ──

    @Test
    void 제작_담당자는_자기_것만_관리자는_전체를_본다() {
        String marker = TestAccounts.newLoginId();
        LoggedIn other = TestProjects.user(api, jdbc, UserRole.PRODUCER);
        TestProjects.create(api, producer, marker + " A1");
        TestProjects.create(api, producer, marker + " A2");
        TestProjects.create(api, other, marker + " B1");
        LoggedIn admin = TestProjects.user(api, jdbc, UserRole.ADMIN);

        assertThat(list("?q=" + marker, producer).get("totalCount").asLong()).isEqualTo(2);
        assertThat(list("?q=" + marker, other).get("totalCount").asLong()).isEqualTo(1);
        assertThat(list("?q=" + marker, admin).get("totalCount").asLong()).isEqualTo(3);
    }

    @Test
    void 검색은_프로젝트명과_책_제목_저자에서_대소문자_없이_부분_일치하고_특수문자는_글자_그대로() {
        String marker = TestAccounts.newLoginId();
        TestProjects.create(api, producer, "name-" + marker);
        TestProjects.addBook(api, producer, TestProjects.create(api, producer, "y"), "title-" + marker);
        TestProjects.addBook(api, producer, TestProjects.create(api, producer, "z"),
                Map.of("title", "z", "author", "author-" + marker.toUpperCase()));
        TestProjects.create(api, producer, "100%_" + marker);
        long deletedBook = TestProjects.addBook(api, producer, TestProjects.create(api, producer, "w"), "gone-" + marker);
        jdbc.update("UPDATE books SET deleted_at = UTC_TIMESTAMP() WHERE id = ?", deletedBook);

        assertThat(list("?q=" + marker, producer).get("totalCount").asLong()).isEqualTo(4);
        assertThat(list("?q=" + "%25_" + marker, producer).get("totalCount").asLong()).isEqualTo(1);
        assertThat(list("?q=" + "nothing-" + marker, producer).get("items").size()).isZero();
    }

    @Test
    void 정렬하고_페이지를_나눈다() {
        String marker = TestAccounts.newLoginId();
        TestProjects.create(api, producer, marker + " b");
        TestProjects.create(api, producer, marker + " a");
        TestProjects.create(api, producer, marker + " c");

        JsonNode first = list("?q=" + marker + "&sort=name&order=asc&size=2&page=0", producer);
        assertThat(names(first)).containsExactly(marker + " a", marker + " b");
        assertThat(first.get("totalCount").asLong()).isEqualTo(3);
        assertThat(first.get("page").asInt()).isZero();
        assertThat(first.get("size").asInt()).isEqualTo(2);
        assertThat(names(list("?q=" + marker + "&sort=name&order=asc&size=2&page=1", producer))).containsExactly(marker + " c");
        assertThat(names(list("?q=" + marker + "&sort=name&order=desc", producer)))
                .containsExactly(marker + " c", marker + " b", marker + " a");
    }

    @Test
    void 목록_항목에_책_수와_주인이_나오고_삭제된_것은_빠진다() {
        String marker = TestAccounts.newLoginId();
        long kept = TestProjects.create(api, producer, marker + " 남김");
        long deleted = TestProjects.create(api, producer, marker + " 삭제");
        TestProjects.addBook(api, producer, kept, "1권");
        long done = TestProjects.addBook(api, producer, kept, "2권");
        long gone = TestProjects.addBook(api, producer, kept, "지운 책");
        TestProjects.setStatus(jdbc, done, "COMPLETED");
        jdbc.update("UPDATE books SET deleted_at = UTC_TIMESTAMP() WHERE id = ?", gone);
        jdbc.update("UPDATE projects SET deleted_at = UTC_TIMESTAMP() WHERE id = ?", deleted);

        JsonNode page = list("?q=" + marker, producer);

        assertThat(page.get("items").size()).isOne();
        JsonNode item = page.get("items").get(0);
        assertThat(item.get("id").asLong()).isEqualTo(kept);
        assertThat(item.get("bookCount").asInt()).isEqualTo(2);
        assertThat(item.get("completedBookCount").asInt()).isEqualTo(1);
        assertThat(item.get("owner").get("id").asLong()).isEqualTo(producer.userId());
        assertThat(item.propertyNames()).containsExactlyInAnyOrder("id", "name", "bookCount", "completedBookCount", "owner",
                "createdAt", "updatedAt");
    }

    @Test
    void 목록_파라미터가_잘못되면_400과_항목_이름() {
        assertThat(fieldNames(assertError(api.get(PROJECTS + "?sort=bookTitle", producer.accessToken()), 400, "INVALID_INPUT")))
                .containsExactly("sort");
        assertThat(fieldNames(assertError(api.get(PROJECTS + "?size=0", producer.accessToken()), 400, "INVALID_INPUT")))
                .containsExactly("size");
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
