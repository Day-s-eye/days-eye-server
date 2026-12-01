package com.dayseye.server.user;

import static com.dayseye.server.support.ApiAssertions.assertError;
import static com.dayseye.server.support.ApiAssertions.assertFieldError;
import static org.assertj.core.api.Assertions.assertThat;

import com.dayseye.server.IntegrationTest;
import com.dayseye.server.support.ApiClient;
import com.dayseye.server.support.TestAccounts;
import com.dayseye.server.support.TestAccounts.Account;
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

/** PATCH /users/me: 이름 수정 */
@IntegrationTest
class UpdateMeApiTest {

    private static final String ME = "/api/v1/users/me";

    @Autowired
    Environment environment;
    @Autowired
    JdbcTemplate jdbc;

    ApiClient api;

    @BeforeEach
    void setUp() {
        api = new ApiClient(environment);
    }

    @Test
    void 이름을_앞뒤_공백을_지워_저장하고_내_정보를_돌려준다() {
        LoggedIn user = TestProjects.user(api, jdbc, UserRole.PRODUCER);

        HttpResponse<String> response = api.send("PATCH", ME, "{\"name\":\"  김담당  \"}", user.accessToken());

        assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
        JsonNode me = ApiClient.json(response);
        assertThat(me.get("name").asString()).isEqualTo("김담당");
        assertThat(me.get("id").asLong()).isEqualTo(user.userId());
        assertThat(me.has("loginId")).isTrue();
        assertThat(jdbc.queryForObject("SELECT name FROM users WHERE id = ?", String.class, user.userId())).isEqualTo("김담당");
        assertThat(ApiClient.json(api.get(ME, user.accessToken())).get("name").asString()).isEqualTo("김담당");
    }

    @Test
    void 빈_요청_null_빈_이름_긴_이름_정의되지_않은_필드는_400() {
        LoggedIn user = TestProjects.user(api, jdbc, UserRole.ADMIN);

        assertError(patch("{}", user), 400, "INVALID_INPUT");
        assertFieldError(patch("{\"name\":null}", user), "INVALID_INPUT", "name");
        assertFieldError(patch("{\"name\":\"   \"}", user), "INVALID_INPUT", "name");
        assertFieldError(patch("{\"name\":\"" + "가".repeat(51) + "\"}", user), "INVALID_INPUT", "name");
        assertFieldError(patch("{\"name\":\"이름\",\"email\":\"a@b.c\"}", user), "INVALID_INPUT", "email");
    }

    @Test
    void 승인_대기는_403_NOT_APPROVED_토큰이_없으면_401() {
        Account pending = TestAccounts.signUp(api);
        String token = TestAccounts.loginOk(api, pending).get("accessToken").asString();

        assertError(api.send("PATCH", ME, "{\"name\":\"새 이름\"}", token), 403, "NOT_APPROVED");
        assertError(api.send("PATCH", ME, "{\"name\":\"새 이름\"}", null), 401, "UNAUTHORIZED");
    }

    private HttpResponse<String> patch(String json, LoggedIn user) {
        return api.send("PATCH", ME, json, user.accessToken());
    }
}
