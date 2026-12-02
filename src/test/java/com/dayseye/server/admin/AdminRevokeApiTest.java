package com.dayseye.server.admin;

import static com.dayseye.server.support.ApiAssertions.assertError;
import static org.assertj.core.api.Assertions.assertThat;

import com.dayseye.server.IntegrationTest;
import com.dayseye.server.support.ApiClient;
import com.dayseye.server.support.TestAccounts;
import com.dayseye.server.support.TestAccounts.Account;
import com.dayseye.server.support.TestProjects;
import com.dayseye.server.support.TestProjects.LoggedIn;
import com.dayseye.server.user.domain.UserRole;
import java.net.http.HttpResponse;
import java.util.Map;
import java.util.stream.StreamSupport;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.env.Environment;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.JsonNode;

/** POST /admin/users/{userId}/revoke (승인 해제) */
@IntegrationTest
class AdminRevokeApiTest {

    private static final String USERS = "/api/v1/admin/users";
    private static final String REFRESH = "/api/v1/auth/refresh";

    @Autowired
    Environment environment;
    @Autowired
    JdbcTemplate jdbc;

    ApiClient api;
    LoggedIn admin;

    @BeforeEach
    void setUp() {
        api = new ApiClient(environment);
        admin = TestProjects.user(api, jdbc, UserRole.ADMIN);
    }

    @Test
    void 승인_해제하면_승인_대기로_돌아가고_토큰이_막히며_다시_승인하면_책을_이어서_쓴다() {
        Account account = TestAccounts.signUp(api);
        TestAccounts.approve(jdbc, account.userId(), UserRole.PRODUCER);
        JsonNode tokens = TestAccounts.loginOk(api, account);
        String accessToken = tokens.get("accessToken").asString();
        long bookId = TestProjects.book(api, new LoggedIn(account.userId(), accessToken), "해제 전 책");
        jdbc.update("UPDATE users SET reject_reason = '예전 사유' WHERE id = ?", account.userId());

        HttpResponse<String> response = revoke(account.userId());

        assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
        JsonNode user = ApiClient.json(response);
        assertThat(user.get("approvalStatus").asString()).isEqualTo("PENDING");
        assertThat(user.get("role").asString()).isEqualTo("PRODUCER");
        assertThat(user.get("processedBy").get("id").asLong()).isEqualTo(admin.userId());
        assertThat(user.get("processedAt").asString()).endsWith("+09:00");
        assertThat(user.get("rejectReason").isNull()).isTrue();

        // 남은 액세스 토큰: 승인 대기라 내 정보만 되고 나머지는 403, 리프레시 토큰은 폐기
        assertThat(api.get("/api/v1/users/me", accessToken).statusCode()).isEqualTo(200);
        assertError(api.get(TestProjects.PROJECTS, accessToken), 403, "NOT_APPROVED");
        assertError(api.post(REFRESH, ApiClient.body(Map.of("refreshToken", tokens.get("refreshToken").asString()))),
                401, "REFRESH_TOKEN_INVALID");
        // 승인 대기 목록에 다시 나온다
        JsonNode pending = ApiClient.json(api.get(USERS + "?approvalStatus=PENDING&size=100&q=" + account.email(), admin.accessToken()));
        assertThat(StreamSupport.stream(pending.get("items").spliterator(), false).map(u -> u.get("id").asLong()))
                .containsExactly(account.userId());

        // 다시 승인하면 책이 그대로 있다
        HttpResponse<String> approved = api.send("POST", USERS + "/" + account.userId() + "/approve",
                ApiClient.body(Map.of("role", "PRODUCER", "org", "도서관")), admin.accessToken());
        assertThat(approved.statusCode()).as(approved.body()).isEqualTo(200);
        assertThat(api.get("/api/v1/books/" + bookId, accessToken).statusCode()).isEqualTo(200);
    }

    @Test
    void 관리자는_본인을_포함해_해제할_수_없다() {
        LoggedIn other = TestProjects.user(api, jdbc, UserRole.ADMIN);

        JsonNode error = assertError(revoke(other.userId()), 409, "INVALID_STATE");
        assertThat(error.get("fields").get(0).get("field").asString()).isEqualTo("userId");
        assertError(revoke(admin.userId()), 409, "INVALID_STATE");
        assertThat(jdbc.queryForObject("SELECT approval_status FROM users WHERE id = ?", String.class, other.userId()))
                .isEqualTo("APPROVED");
    }

    @Test
    void 승인되지_않았거나_이미_해제했으면_409_없거나_탈퇴했으면_404() {
        LoggedIn producer = TestProjects.user(api, jdbc, UserRole.PRODUCER);
        Account pending = TestAccounts.signUp(api);
        Account rejected = TestAccounts.signUp(api);
        TestAccounts.reject(jdbc, rejected.userId());
        Account withdrawn = TestAccounts.signUp(api);
        TestAccounts.approve(jdbc, withdrawn.userId(), UserRole.PRODUCER);
        jdbc.update("UPDATE users SET withdrawn_at = UTC_TIMESTAMP() WHERE id = ?", withdrawn.userId());

        assertThat(revoke(producer.userId()).statusCode()).isEqualTo(200);
        assertError(revoke(producer.userId()), 409, "INVALID_STATE");
        assertError(revoke(pending.userId()), 409, "INVALID_STATE");
        assertError(revoke(rejected.userId()), 409, "INVALID_STATE");
        assertError(revoke(withdrawn.userId()), 404, "USER_NOT_FOUND");
        assertError(revoke(999_999_999L), 404, "USER_NOT_FOUND");
    }

    @Test
    void 관리자가_아니면_403() {
        LoggedIn producer = TestProjects.user(api, jdbc, UserRole.PRODUCER);
        LoggedIn target = TestProjects.user(api, jdbc, UserRole.PRODUCER);

        assertError(api.send("POST", USERS + "/" + target.userId() + "/revoke", null, producer.accessToken()), 403, "FORBIDDEN");
        assertError(api.send("POST", USERS + "/" + target.userId() + "/revoke", null, null), 401, "UNAUTHORIZED");
    }

    private HttpResponse<String> revoke(long userId) {
        return api.send("POST", USERS + "/" + userId + "/revoke", null, admin.accessToken());
    }
}
