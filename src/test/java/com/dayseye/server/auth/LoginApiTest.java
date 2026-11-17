package com.dayseye.server.auth;

import static com.dayseye.server.support.ApiAssertions.assertError;
import static org.assertj.core.api.Assertions.assertThat;

import com.dayseye.server.IntegrationTest;
import com.dayseye.server.support.ApiClient;
import com.dayseye.server.support.Concurrent;
import com.dayseye.server.support.TestAccounts;
import com.dayseye.server.support.TestAccounts.Account;
import com.dayseye.server.user.domain.UserRole;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.env.Environment;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.JsonNode;

/** POST /auth/login: 같은 오류로 아이디 존재 숨기기, 5회 실패 10분 잠금, 반려 확인 순서 */
@IntegrationTest
class LoginApiTest {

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
    void 로그인하면_토큰과_내_정보를_주고_마지막_로그인_시각을_기록한다() {
        Account account = TestAccounts.signUp(api);
        TestAccounts.approve(jdbc, account.userId(), UserRole.PRODUCER);

        JsonNode tokens = TestAccounts.loginOk(api, account);

        assertThat(tokens.get("accessToken").asString()).isNotBlank();
        assertThat(tokens.get("refreshToken").asString()).hasSize(43);
        JsonNode user = tokens.get("user");
        assertThat(user.get("id").asLong()).isEqualTo(account.userId());
        assertThat(user.get("approvalStatus").asString()).isEqualTo("APPROVED");
        assertThat(user.get("role").asString()).isEqualTo("PRODUCER");
        assertThat(user.get("lastLoginAt").asString()).endsWith("+09:00");
        assertThat(jdbc.queryForObject("SELECT last_login_at FROM users WHERE id = ?", Object.class, account.userId()))
                .isNotNull();
        String hash = jdbc.queryForObject("SELECT token_hash FROM refresh_tokens WHERE user_id = ?", String.class,
                account.userId());
        assertThat(hash).hasSize(64).isNotEqualTo(tokens.get("refreshToken").asString());
    }

    @Test
    void 아이디는_대소문자를_구분하지_않는다() {
        Account account = TestAccounts.signUp(api);

        assertThat(TestAccounts.login(api, account.loginId().toUpperCase(), account.password()).statusCode()).isEqualTo(200);
    }

    @Test
    void 첫_관리자_계정으로_로그인할_수_있다() {
        JsonNode tokens = ApiClient.json(TestAccounts.login(api, "admin", "Admin1234!"));

        assertThat(tokens.get("user").get("role").asString()).isEqualTo("ADMIN");
        assertThat(tokens.get("user").get("loginId").asString()).isEqualTo("admin");
    }

    @Test
    void 없는_아이디와_틀린_비밀번호는_같은_401_INVALID_CREDENTIALS() {
        Account account = TestAccounts.signUp(api);

        JsonNode wrongPassword = assertError(TestAccounts.login(api, account.loginId(), "Wrong1234!"), 401, "INVALID_CREDENTIALS");
        JsonNode unknownId = assertError(TestAccounts.login(api, "nosuchuser1", "Wrong1234!"), 401, "INVALID_CREDENTIALS");

        assertThat(unknownId).isEqualTo(wrongPassword);
    }

    @Test
    void 다섯_번째로_틀린_응답부터_423이고_잠긴_동안은_맞는_비밀번호도_423() {
        Account account = TestAccounts.signUp(api);

        for (int i = 1; i <= 4; i++) {
            assertError(TestAccounts.login(api, account.loginId(), "Wrong1234!"), 401, "INVALID_CREDENTIALS");
        }
        assertError(TestAccounts.login(api, account.loginId(), "Wrong1234!"), 423, "ACCOUNT_LOCKED");
        assertError(TestAccounts.login(api, account.loginId(), account.password()), 423, "ACCOUNT_LOCKED");

        Map<String, Object> row = credential(account.userId());
        assertThat(row.get("failed_login_count")).isEqualTo(5);
        assertThat(row.get("locked_until")).isNotNull();
        Integer minutes = jdbc.queryForObject(
                "SELECT TIMESTAMPDIFF(MINUTE, UTC_TIMESTAMP(), locked_until) FROM local_credentials WHERE user_id = ?",
                Integer.class, account.userId());
        assertThat(minutes).isBetween(9, 10);
    }

    @Test
    void 잠금_시간이_지나면_로그인되고_실패_횟수는_0부터_다시_센다() {
        Account account = TestAccounts.signUp(api);
        jdbc.update("""
                UPDATE local_credentials SET failed_login_count = 5, locked_until = UTC_TIMESTAMP() - INTERVAL 1 SECOND
                WHERE user_id = ?
                """, account.userId());

        assertError(TestAccounts.login(api, account.loginId(), "Wrong1234!"), 401, "INVALID_CREDENTIALS");
        assertThat(credential(account.userId()).get("failed_login_count")).isEqualTo(1);
        assertThat(credential(account.userId()).get("locked_until")).isNull();

        assertThat(TestAccounts.login(api, account.loginId(), account.password()).statusCode()).isEqualTo(200);
        assertThat(credential(account.userId()).get("failed_login_count")).isEqualTo(0);
    }

    @Test
    void 로그인에_성공하면_실패_횟수를_0으로() {
        Account account = TestAccounts.signUp(api);
        TestAccounts.login(api, account.loginId(), "Wrong1234!");
        TestAccounts.login(api, account.loginId(), "Wrong1234!");

        TestAccounts.loginOk(api, account);

        assertThat(credential(account.userId()).get("failed_login_count")).isEqualTo(0);
    }

    @Test
    void 동시에_여러_번_틀려도_실패_횟수를_빠짐없이_센다() throws Exception {
        Account account = TestAccounts.signUp(api);

        List<Integer> statuses = Concurrent.run(4,
                () -> TestAccounts.login(api, account.loginId(), "Wrong1234!").statusCode());

        assertThat(statuses).containsOnly(401);
        assertThat(credential(account.userId()).get("failed_login_count")).isEqualTo(4);
    }

    @Test
    void 규칙_밖_문자가_들어간_비밀번호는_틀린_것으로_센다() {
        Account account = TestAccounts.signUp(api);

        assertError(TestAccounts.login(api, account.loginId(), "Passw0rd! 한글"), 401, "INVALID_CREDENTIALS");

        assertThat(credential(account.userId()).get("failed_login_count")).isEqualTo(1);
    }

    @Test
    void 반려된_계정은_비밀번호가_맞을_때만_403_ACCOUNT_REJECTED() {
        Account account = TestAccounts.signUp(api);
        TestAccounts.reject(jdbc, account.userId());

        assertError(TestAccounts.login(api, account.loginId(), "Wrong1234!"), 401, "INVALID_CREDENTIALS");
        assertError(TestAccounts.login(api, account.loginId(), account.password()), 403, "ACCOUNT_REJECTED");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM refresh_tokens WHERE user_id = ?", Integer.class,
                account.userId())).isZero();
    }

    @Test
    void 아이디나_비밀번호가_비어_있으면_400() {
        JsonNode body = assertError(api.post(TestAccounts.LOGIN, ApiClient.body(Map.of("loginId", ""))), 400, "INVALID_INPUT");

        assertThat(body.get("fields").size()).isEqualTo(2);
    }

    private Map<String, Object> credential(long userId) {
        return jdbc.queryForMap("SELECT failed_login_count, locked_until FROM local_credentials WHERE user_id = ?", userId);
    }
}
