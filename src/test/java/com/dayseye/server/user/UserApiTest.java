package com.dayseye.server.user;

import static com.dayseye.server.support.ApiAssertions.assertError;
import static org.assertj.core.api.Assertions.assertThat;

import com.dayseye.server.IntegrationTest;
import com.dayseye.server.common.security.JwtProvider;
import com.dayseye.server.support.ApiClient;
import com.dayseye.server.support.TestAccounts;
import com.dayseye.server.support.TestAccounts.Account;
import com.dayseye.server.support.TestUsers;
import com.dayseye.server.user.domain.ApprovalStatus;
import com.dayseye.server.user.domain.UserRole;
import java.net.http.HttpResponse;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.env.Environment;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.JsonNode;

/** GET /users/me, PUT /users/me/password */
@IntegrationTest
class UserApiTest {

    private static final String ME = "/api/v1/users/me";
    private static final String PASSWORD = "/api/v1/users/me/password";

    @Autowired
    Environment environment;
    @Autowired
    JdbcTemplate jdbc;
    @Autowired
    JwtProvider jwtProvider;

    ApiClient api;

    @BeforeEach
    void setUp() {
        api = new ApiClient(environment);
    }

    @Test
    void 내_정보는_모든_필드를_빠짐없이_준다() {
        Account account = TestAccounts.signUp(api);
        TestAccounts.approve(jdbc, account.userId(), UserRole.FINAL_REVIEWER);
        String accessToken = TestAccounts.loginOk(api, account).get("accessToken").asString();

        JsonNode me = ApiClient.json(api.get(ME, accessToken));

        assertThat(me.propertyNames()).containsExactlyInAnyOrder("id", "name", "email", "org", "approvalStatus", "role",
                "loginId", "socialProviders", "lastLoginAt", "createdAt");
        assertThat(me.get("role").asString()).isEqualTo("FINAL_REVIEWER");
        assertThat(me.get("org").isNull()).isTrue();
    }

    @Test
    void 소셜_계정이_연결되어_있으면_socialProviders에_나온다() {
        long userId = TestUsers.insert(jdbc, ApprovalStatus.APPROVED, UserRole.PRODUCER);
        jdbc.update("INSERT INTO social_accounts (user_id, provider, provider_subject) VALUES (?, 'APPLE', ?), (?, 'GOOGLE', ?)",
                userId, "apple-" + userId, userId, "google-" + userId);

        JsonNode me = ApiClient.json(api.get(ME, jwtProvider.issueAccessToken(userId)));

        assertThat(me.get("loginId").isNull()).isTrue();
        assertThat(me.get("socialProviders").get(0).asString()).isEqualTo("GOOGLE");
        assertThat(me.get("socialProviders").get(1).asString()).isEqualTo("APPLE");
    }

    @Test
    void 승인_대기도_내_정보는_볼_수_있고_반려는_403() {
        Account pending = TestAccounts.signUp(api);
        String pendingToken = TestAccounts.loginOk(api, pending).get("accessToken").asString();
        assertThat(api.get(ME, pendingToken).statusCode()).isEqualTo(200);

        TestAccounts.reject(jdbc, pending.userId());
        assertError(api.get(ME, pendingToken), 403, "ACCOUNT_REJECTED");
    }

    @Test
    void 비밀번호를_바꾸면_새_비밀번호로_로그인하고_리프레시_토큰은_모두_폐기된다() {
        Account account = TestAccounts.signUp(api);
        JsonNode login = TestAccounts.loginOk(api, account);
        String accessToken = login.get("accessToken").asString();

        HttpResponse<String> response = changePassword(accessToken, account.password(), "NewPassw0rd!");

        assertThat(response.statusCode()).isEqualTo(204);
        assertError(api.post("/api/v1/auth/refresh", ApiClient.body(Map.of("refreshToken", login.get("refreshToken").asString()))),
                401, "REFRESH_TOKEN_INVALID");
        assertError(TestAccounts.login(api, account.loginId(), account.password()), 401, "INVALID_CREDENTIALS");
        assertThat(TestAccounts.login(api, account.loginId(), "NewPassw0rd!").statusCode()).isEqualTo(200);
        // 이미 발급된 액세스 토큰은 만료까지 유효
        assertThat(api.get(ME, accessToken).statusCode()).isEqualTo(200);
    }

    @Test
    void 현재_비밀번호가_틀리면_400_CURRENT_PASSWORD_MISMATCH_다섯_번째부터_423이고_로그인도_잠긴다() {
        Account account = TestAccounts.signUp(api);
        String accessToken = TestAccounts.loginOk(api, account).get("accessToken").asString();

        for (int i = 1; i <= 4; i++) {
            JsonNode body = assertError(changePassword(accessToken, "Wrong1234!", "NewPassw0rd!"), 400, "CURRENT_PASSWORD_MISMATCH");
            assertThat(body.get("fields").get(0).get("field").asString()).isEqualTo("currentPassword");
        }
        assertError(changePassword(accessToken, "Wrong1234!", "NewPassw0rd!"), 423, "ACCOUNT_LOCKED");
        assertError(changePassword(accessToken, account.password(), "NewPassw0rd!"), 423, "ACCOUNT_LOCKED");
        assertError(TestAccounts.login(api, account.loginId(), account.password()), 423, "ACCOUNT_LOCKED");
    }

    @Test
    void 로그인_실패와_비밀번호_변경_실패는_합산한다() {
        Account account = TestAccounts.signUp(api);
        String accessToken = TestAccounts.loginOk(api, account).get("accessToken").asString();
        for (int i = 0; i < 4; i++) {
            TestAccounts.login(api, account.loginId(), "Wrong1234!");
        }

        assertError(changePassword(accessToken, "Wrong1234!", "NewPassw0rd!"), 423, "ACCOUNT_LOCKED");
    }

    @Test
    void 새_비밀번호가_규칙에_맞지_않으면_400이고_실패_횟수는_세지_않는다() {
        Account account = TestAccounts.signUp(api);
        String accessToken = TestAccounts.loginOk(api, account).get("accessToken").asString();

        JsonNode body = assertError(changePassword(accessToken, "Wrong1234!", "nospecial1"), 400, "INVALID_INPUT");

        assertThat(body.get("fields").get(0).get("field").asString()).isEqualTo("newPassword");
        assertThat(jdbc.queryForObject("SELECT failed_login_count FROM local_credentials WHERE user_id = ?", Integer.class,
                account.userId())).isZero();
    }

    @Test
    void 소셜_전용_가입자는_409_NO_LOCAL_ACCOUNT() {
        long userId = TestUsers.insert(jdbc, ApprovalStatus.APPROVED, UserRole.PRODUCER);

        assertError(changePassword(jwtProvider.issueAccessToken(userId), "Whatever1!", "NewPassw0rd!"), 409, "NO_LOCAL_ACCOUNT");
    }

    @Test
    void 토큰이_없으면_401() {
        assertError(api.get(ME), 401, "UNAUTHORIZED");
        assertError(api.send("PUT", PASSWORD, "{}", null), 401, "UNAUTHORIZED");
    }

    private HttpResponse<String> changePassword(String accessToken, String current, String next) {
        return api.send("PUT", PASSWORD, ApiClient.body(Map.of("currentPassword", current, "newPassword", next)), accessToken);
    }
}
