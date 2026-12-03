package com.dayseye.server.book;

import static org.assertj.core.api.Assertions.assertThat;

import com.dayseye.server.IntegrationTest;
import com.dayseye.server.support.ApiAssertions;
import com.dayseye.server.support.ApiClient;
import com.dayseye.server.support.TestProjects;
import com.dayseye.server.support.TestProjects.LoggedIn;
import com.dayseye.server.user.domain.UserRole;
import java.net.http.HttpResponse;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.env.Environment;
import org.springframework.jdbc.core.JdbcTemplate;

/** 책을 다른 프로젝트로 옮기기 (POST /projects/{projectId}/books/move): 전부 또는 하나도 안 옮김, 권한 */
@IntegrationTest
class BookMoveApiTest {

    @Autowired
    Environment environment;
    @Autowired
    JdbcTemplate jdbc;

    ApiClient api;
    LoggedIn owner;
    long from;
    long to;

    @BeforeEach
    void setUp() {
        api = new ApiClient(environment);
        owner = TestProjects.user(api, jdbc, UserRole.PRODUCER);
        from = TestProjects.create(api, owner, "원래 프로젝트");
        to = TestProjects.create(api, owner, "받을 프로젝트");
    }

    @Test
    void 여러_권을_한_번에_옮기고_진행_상태는_그대로() {
        long a = TestProjects.addBook(api, owner, from, "가");
        long b = TestProjects.addBook(api, owner, from, "나");
        long already = TestProjects.addBook(api, owner, to, "다");
        TestProjects.setStatus(jdbc, b, "COMPLETED");

        HttpResponse<String> response = move(to, List.of(a, b, already));

        assertThat(response.statusCode()).as(response.body()).isEqualTo(204);
        assertThat(projectOf(a)).isEqualTo(to);
        assertThat(projectOf(b)).isEqualTo(to);
        assertThat(projectOf(already)).isEqualTo(to);
        assertThat(jdbc.queryForObject("SELECT status FROM books WHERE id = ?", String.class, b)).isEqualTo("COMPLETED");
        // 빈 프로젝트는 남는다
        JsonBooks list = books(from);
        assertThat(list.status()).isEqualTo(200);
        assertThat(list.count()).isZero();
        assertThat(books(to).count()).isEqualTo(3);
    }

    @Test
    void 하나라도_없으면_404이고_아무것도_옮기지_않는다() {
        long a = TestProjects.addBook(api, owner, from, "가");
        long deleted = TestProjects.addBook(api, owner, from, "지운 책");
        api.send("DELETE", TestProjects.BOOKS + "/" + deleted, null, owner.accessToken());

        ApiAssertions.assertError(move(to, List.of(a, deleted)), 404, "BOOK_NOT_FOUND");
        ApiAssertions.assertError(move(to, List.of(a, 999_999_999L)), 404, "BOOK_NOT_FOUND");
        ApiAssertions.assertError(move(999_999_999L, List.of(a)), 404, "PROJECT_NOT_FOUND");
        assertThat(projectOf(a)).isEqualTo(from);
    }

    @Test
    void 남의_책이나_남의_프로젝트면_403() {
        long mine = TestProjects.addBook(api, owner, from, "내 책");
        LoggedIn other = TestProjects.user(api, jdbc, UserRole.PRODUCER);
        long othersProject = TestProjects.create(api, other, "남의 프로젝트");
        long othersBook = TestProjects.addBook(api, other, othersProject, "남의 책");

        ApiAssertions.assertError(move(to, List.of(mine, othersBook)), 403, "FORBIDDEN");
        ApiAssertions.assertError(move(othersProject, List.of(mine)), 403, "FORBIDDEN");
        LoggedIn admin = TestProjects.user(api, jdbc, UserRole.ADMIN);
        ApiAssertions.assertError(api.send("POST", path(to), ApiClient.body(Map.of("bookIds", List.of(mine))),
                admin.accessToken()), 403, "FORBIDDEN");
        assertThat(projectOf(mine)).isEqualTo(from);
        assertThat(projectOf(othersBook)).isEqualTo(othersProject);
    }

    @Test
    void 입력이_틀리면_400() {
        long a = TestProjects.addBook(api, owner, from, "가");

        ApiAssertions.assertError(move(to, List.of()), 400, "INVALID_INPUT");
        ApiAssertions.assertError(move(to, List.of(a, a)), 400, "INVALID_INPUT");
        ApiAssertions.assertError(api.send("POST", path(to), "{}", owner.accessToken()), 400, "INVALID_INPUT");
        ApiAssertions.assertError(api.send("POST", path(to), ApiClient.body(Map.of("bookIds", List.of(a), "projectId", from)),
                owner.accessToken()), 400, "INVALID_INPUT");
    }

    private HttpResponse<String> move(long projectId, List<Long> bookIds) {
        return api.send("POST", path(projectId), ApiClient.body(Map.of("bookIds", bookIds)), owner.accessToken());
    }

    private static String path(long projectId) {
        return TestProjects.PROJECTS + "/" + projectId + "/books/move";
    }

    private long projectOf(long bookId) {
        return TestProjects.projectIdOf(jdbc, bookId);
    }

    private JsonBooks books(long projectId) {
        HttpResponse<String> response = api.get(TestProjects.PROJECTS + "/" + projectId + "/books", owner.accessToken());
        return new JsonBooks(response.statusCode(), ApiClient.json(response).get("items").size());
    }

    private record JsonBooks(int status, int count) {
    }
}
