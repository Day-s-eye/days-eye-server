package com.dayseye.server.auth;

import static com.dayseye.server.support.ApiAssertions.assertError;
import static org.assertj.core.api.Assertions.assertThat;

import com.dayseye.server.IntegrationTest;
import com.dayseye.server.support.ApiClient;
import com.dayseye.server.support.TestAccounts;
import com.dayseye.server.support.TestAccounts.Account;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.env.Environment;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.JsonNode;

/** POST /auth/refresh, POST /auth/logout */
@IntegrationTest
class TokenApiTest {

    private static final String REFRESH = "/api/v1/auth/refresh";
    private static final String LOGOUT = "/api/v1/auth/logout";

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
    void 재발급하면_새_토큰을_주고_내_정보도_함께_준다() {
        Account account = TestAccounts.signUp(api);
        JsonNode login = TestAccounts.loginOk(api, account);

        JsonNode refreshed = ApiClient.json(api.post(REFRESH, refreshBody(login.get("refreshToken").asString())));

        assertThat(refreshed.get("accessTokenExpiresIn").asLong()).isEqualTo(1800);
        assertThat(refreshed.get("refreshTokenExpiresIn").asLong()).isEqualTo(1_209_600);
        assertThat(refreshed.get("user").get("loginId").asString()).isEqualTo(account.loginId());
    }

    @Test
    void 없는_토큰과_만료된_토큰은_401_REFRESH_TOKEN_INVALID() {
        Account account = TestAccounts.signUp(api);
        String refreshToken = TestAccounts.loginOk(api, account).get("refreshToken").asString();
        jdbc.update("UPDATE refresh_tokens SET expires_at = UTC_TIMESTAMP() - INTERVAL 1 SECOND WHERE user_id = ?",
                account.userId());

        assertError(api.post(REFRESH, refreshBody("no-such-token")), 401, "REFRESH_TOKEN_INVALID");
        assertError(api.post(REFRESH, refreshBody(refreshToken)), 401, "REFRESH_TOKEN_INVALID");
    }

    @Test
    void 반려된_사용자는_재발급하지_않는다() {
        Account account = TestAccounts.signUp(api);
        String refreshToken = TestAccounts.loginOk(api, account).get("refreshToken").asString();
        TestAccounts.reject(jdbc, account.userId());

        assertError(api.post(REFRESH, refreshBody(refreshToken)), 401, "REFRESH_TOKEN_INVALID");
    }

    @Test
    void 로그아웃은_그_토큰만_폐기하고_다른_기기는_유지한다() {
        Account account = TestAccounts.signUp(api);
        String phone = TestAccounts.loginOk(api, account).get("refreshToken").asString();
        String web = TestAccounts.loginOk(api, account).get("refreshToken").asString();

        assertThat(api.post(LOGOUT, refreshBody(phone)).statusCode()).isEqualTo(204);

        assertError(api.post(REFRESH, refreshBody(phone)), 401, "REFRESH_TOKEN_INVALID");
        assertThat(api.post(REFRESH, refreshBody(web)).statusCode()).isEqualTo(200);
    }

    @Test
    void 로그아웃은_여러_번_해도_204이고_없는_토큰도_204() {
        Account account = TestAccounts.signUp(api);
        String refreshToken = TestAccounts.loginOk(api, account).get("refreshToken").asString();

        assertThat(api.post(LOGOUT, refreshBody(refreshToken)).statusCode()).isEqualTo(204);
        assertThat(api.post(LOGOUT, refreshBody(refreshToken)).statusCode()).isEqualTo(204);
        assertThat(api.post(LOGOUT, refreshBody("no-such-token")).statusCode()).isEqualTo(204);
    }

    @Test
    void 만료되거나_위조된_액세스_토큰을_보내도_재발급과_로그아웃은_된다() {
        Account account = TestAccounts.signUp(api);
        String refreshToken = TestAccounts.loginOk(api, account).get("refreshToken").asString();

        var refreshed = api.send("POST", REFRESH, refreshBody(refreshToken), "forged.access.token");
        assertThat(refreshed.statusCode()).isEqualTo(200);
        String newToken = ApiClient.json(refreshed).get("refreshToken").asString();
        assertThat(api.send("POST", LOGOUT, refreshBody(newToken), "forged.access.token").statusCode()).isEqualTo(204);
    }

    @Test
    void 리프레시_토큰을_빠뜨리면_400() {
        assertError(api.post(REFRESH, "{}"), 400, "INVALID_INPUT");
        assertError(api.post(LOGOUT, "{}"), 400, "INVALID_INPUT");
    }

    private static String refreshBody(String token) {
        return ApiClient.body(Map.of("refreshToken", token));
    }
}
