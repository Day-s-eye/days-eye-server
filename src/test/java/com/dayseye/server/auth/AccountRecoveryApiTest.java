package com.dayseye.server.auth;

import static com.dayseye.server.support.ApiAssertions.assertError;
import static com.dayseye.server.support.ApiAssertions.eventually;
import static org.assertj.core.api.Assertions.assertThat;

import com.dayseye.server.IntegrationTest;
import com.dayseye.server.notification.service.MailMessage;
import com.dayseye.server.support.ApiClient;
import com.dayseye.server.support.Concurrent;
import com.dayseye.server.support.FakeMailGateway;
import com.dayseye.server.support.TestAccounts;
import com.dayseye.server.support.TestAccounts.Account;
import com.dayseye.server.support.TestUsers;
import com.dayseye.server.user.domain.ApprovalStatus;
import java.net.http.HttpResponse;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.env.Environment;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.JsonNode;

/** POST /auth/email-codes, /auth/find-id, /auth/reset-password */
@IntegrationTest
class AccountRecoveryApiTest {

    private static final String EMAIL_CODES = "/api/v1/auth/email-codes";
    private static final String FIND_ID = "/api/v1/auth/find-id";
    private static final String RESET_PASSWORD = "/api/v1/auth/reset-password";
    private static final Pattern CODE_IN_MAIL = Pattern.compile("인증 코드: (\\d{6})");

    @Autowired
    Environment environment;
    @Autowired
    JdbcTemplate jdbc;
    @Autowired
    FakeMailGateway mailGateway;

    ApiClient api;

    @BeforeEach
    void setUp() {
        api = new ApiClient(environment);
    }

    // ── 인증 코드 발송 ──

    @Test
    void 코드를_메일로_보내고_DB에는_해시만_저장한다() {
        Account account = TestAccounts.signUp(api);

        HttpResponse<String> response = requestCode(account.email(), "RESET_PW");

        assertThat(response.statusCode()).isEqualTo(202);
        assertThat(ApiClient.json(response).get("expiresIn").asLong()).isEqualTo(600);
        String code = codeFromMail(account.email());
        Map<String, Object> row = jdbc.queryForMap("SELECT * FROM email_codes WHERE email = ?", account.email());
        assertThat(row.get("purpose")).isEqualTo("RESET_PW");
        assertThat((String) row.get("code_hash")).hasSize(64).isNotEqualTo(code);
        assertThat(jdbc.queryForObject("SELECT TIMESTAMPDIFF(SECOND, created_at, expires_at) FROM email_codes WHERE email = ?",
                Integer.class, account.email())).isEqualTo(600);
    }

    @Test
    void 등록되지_않은_이메일은_404_EMAIL_NOT_FOUND() {
        assertError(requestCode("nobody-" + TestAccounts.newLoginId() + "@test.local", "FIND_ID"), 404, "EMAIL_NOT_FOUND");
    }

    @Test
    void 소셜_전용_가입자는_409_NO_LOCAL_ACCOUNT() {
        long socialOnly = TestUsers.insert(jdbc, ApprovalStatus.APPROVED, null);
        String email = jdbc.queryForObject("SELECT email FROM users WHERE id = ?", String.class, socialOnly);

        assertError(requestCode(email, "FIND_ID"), 409, "NO_LOCAL_ACCOUNT");
    }

    @Test
    void 같은_이메일_용도로_60초_안에_다시_요청하면_429_다른_용도는_된다() {
        Account account = TestAccounts.signUp(api);

        assertThat(requestCode(account.email(), "FIND_ID").statusCode()).isEqualTo(202);
        assertError(requestCode(account.email(), "FIND_ID"), 429, "TOO_MANY_REQUESTS");
        assertThat(requestCode(account.email(), "RESET_PW").statusCode()).isEqualTo(202);
    }

    @Test
    void 같은_이메일로_24시간에_10회를_넘으면_429() {
        Account account = TestAccounts.signUp(api);
        for (int i = 0; i < 10; i++) {
            jdbc.update("""
                    INSERT INTO email_codes (email, purpose, code_hash, expires_at, created_at)
                    VALUES (?, 'FIND_ID', REPEAT('0', 64), UTC_TIMESTAMP(), UTC_TIMESTAMP() - INTERVAL 2 HOUR)
                    """, account.email());
        }

        assertError(requestCode(account.email(), "RESET_PW"), 429, "TOO_MANY_REQUESTS");
    }

    @Test
    void 동시에_요청해도_코드는_하나만_발급한다() throws Exception {
        Account account = TestAccounts.signUp(api);

        List<Integer> statuses = Concurrent.run(5, () -> requestCode(account.email(), "FIND_ID").statusCode());

        assertThat(statuses).containsOnlyOnce(202).containsOnly(202, 429);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM email_codes WHERE email = ?", Integer.class, account.email()))
                .isOne();
    }

    @Test
    void 용도에_없는_값은_400과_항목_이름() {
        JsonNode body = assertError(api.post(EMAIL_CODES, ApiClient.body(Map.of("email", "a@test.local", "purpose", "LOGIN"))),
                400, "INVALID_INPUT");

        assertThat(body.get("fields").get(0).get("field").asString()).isEqualTo("purpose");
    }

    // ── 아이디 찾기 ──

    @Test
    void 코드가_맞으면_가린_아이디를_주고_전체_아이디는_메일로_보낸다() {
        Account account = TestAccounts.signUp(api);
        requestCode(account.email(), "FIND_ID");
        String code = codeFromMail(account.email());

        HttpResponse<String> response = api.post(FIND_ID, verifyBody(account.email(), code));

        assertThat(response.statusCode()).isEqualTo(200);
        String masked = ApiClient.json(response).get("maskedLoginId").asString();
        assertThat(masked).isEqualTo(account.loginId().substring(0, 3) + "*".repeat(account.loginId().length() - 3));
        eventually(() -> mailGateway.sentTo(account.email()).stream()
                .anyMatch(m -> m.subject().contains("아이디 안내") && m.body().contains(account.loginId())));
    }

    @Test
    void 한_번_쓴_코드는_다시_쓸_수_없다() {
        Account account = TestAccounts.signUp(api);
        requestCode(account.email(), "FIND_ID");
        String code = codeFromMail(account.email());

        assertThat(api.post(FIND_ID, verifyBody(account.email(), code)).statusCode()).isEqualTo(200);
        assertError(api.post(FIND_ID, verifyBody(account.email(), code)), 400, "CODE_MISMATCH");
    }

    @Test
    void 다섯_번_틀린_뒤에는_맞는_코드도_CODE_ATTEMPTS_EXCEEDED() {
        Account account = TestAccounts.signUp(api);
        requestCode(account.email(), "FIND_ID");
        String code = codeFromMail(account.email());
        String wrong = code.equals("000000") ? "111111" : "000000";

        for (int i = 0; i < 5; i++) {
            JsonNode body = assertError(api.post(FIND_ID, verifyBody(account.email(), wrong)), 400, "CODE_MISMATCH");
            assertThat(body.get("fields").get(0).get("field").asString()).isEqualTo("code");
        }
        assertError(api.post(FIND_ID, verifyBody(account.email(), code)), 400, "CODE_ATTEMPTS_EXCEEDED");
    }

    @Test
    void 십_분이_지난_코드는_CODE_EXPIRED() {
        Account account = TestAccounts.signUp(api);
        requestCode(account.email(), "FIND_ID");
        String code = codeFromMail(account.email());
        jdbc.update("UPDATE email_codes SET expires_at = UTC_TIMESTAMP() - INTERVAL 1 SECOND WHERE email = ?", account.email());

        assertError(api.post(FIND_ID, verifyBody(account.email(), code)), 400, "CODE_EXPIRED");
    }

    @Test
    void 다른_용도로_받은_코드나_없는_이메일은_CODE_MISMATCH() {
        Account account = TestAccounts.signUp(api);
        requestCode(account.email(), "RESET_PW");
        String resetCode = codeFromMail(account.email());

        assertError(api.post(FIND_ID, verifyBody(account.email(), resetCode)), 400, "CODE_MISMATCH");
        assertError(api.post(FIND_ID, verifyBody("nobody@test.local", "123456")), 400, "CODE_MISMATCH");
    }

    @Test
    void 새_코드를_받으면_예전_코드는_쓸_수_없다() {
        Account account = TestAccounts.signUp(api);
        requestCode(account.email(), "FIND_ID");
        String oldCode = codeFromMail(account.email());
        jdbc.update("UPDATE email_codes SET created_at = created_at - INTERVAL 2 MINUTE WHERE email = ?", account.email());
        requestCode(account.email(), "FIND_ID");
        eventually(() -> codesInMail(account.email()).size() == 2);
        String newCode = codesInMail(account.email()).getLast();

        if (!oldCode.equals(newCode)) {
            assertError(api.post(FIND_ID, verifyBody(account.email(), oldCode)), 400, "CODE_MISMATCH");
        }
        assertThat(api.post(FIND_ID, verifyBody(account.email(), newCode)).statusCode()).isEqualTo(200);
    }

    @Test
    void 같은_코드를_동시에_제출해도_한_번만_사용된다() throws Exception {
        Account account = TestAccounts.signUp(api);
        requestCode(account.email(), "FIND_ID");
        String code = codeFromMail(account.email());

        List<Integer> statuses = Concurrent.run(4, () -> api.post(FIND_ID, verifyBody(account.email(), code)).statusCode());

        assertThat(statuses).containsOnlyOnce(200).containsOnly(200, 400);
    }

    // ── 비밀번호 재설정 ──

    @Test
    void 재설정하면_새_비밀번호로만_로그인되고_모든_기기가_로그아웃되며_잠금도_풀린다() {
        Account account = TestAccounts.signUp(api);
        String refreshToken = TestAccounts.loginOk(api, account).get("refreshToken").asString();
        jdbc.update("UPDATE local_credentials SET failed_login_count = 5, locked_until = UTC_TIMESTAMP() + INTERVAL 10 MINUTE"
                + " WHERE user_id = ?", account.userId());
        requestCode(account.email(), "RESET_PW");
        String code = codeFromMail(account.email());

        HttpResponse<String> response = api.post(RESET_PASSWORD, resetBody(account.email(), code, "NewPassw0rd!"));

        assertThat(response.statusCode()).isEqualTo(204);
        assertError(TestAccounts.login(api, account.loginId(), account.password()), 401, "INVALID_CREDENTIALS");
        assertThat(TestAccounts.login(api, account.loginId(), "NewPassw0rd!").statusCode()).isEqualTo(200);
        assertError(api.post("/api/v1/auth/refresh", ApiClient.body(Map.of("refreshToken", refreshToken))),
                401, "REFRESH_TOKEN_INVALID");
    }

    @Test
    void 새_비밀번호가_규칙에_맞지_않으면_400이고_코드_시도_횟수는_세지_않는다() {
        Account account = TestAccounts.signUp(api);
        requestCode(account.email(), "RESET_PW");
        String code = codeFromMail(account.email());

        JsonNode body = assertError(api.post(RESET_PASSWORD, resetBody(account.email(), "000000", "short")), 400, "INVALID_INPUT");

        assertThat(body.get("fields").get(0).get("field").asString()).isEqualTo("newPassword");
        assertThat(jdbc.queryForObject("SELECT attempt_count FROM email_codes WHERE email = ?", Integer.class, account.email()))
                .isZero();
        assertThat(api.post(RESET_PASSWORD, resetBody(account.email(), code, "NewPassw0rd!")).statusCode()).isEqualTo(204);
    }

    @Test
    void 아이디_찾기_코드로는_재설정할_수_없다() {
        Account account = TestAccounts.signUp(api);
        requestCode(account.email(), "FIND_ID");
        String code = codeFromMail(account.email());

        assertError(api.post(RESET_PASSWORD, resetBody(account.email(), code, "NewPassw0rd!")), 400, "CODE_MISMATCH");
    }

    private HttpResponse<String> requestCode(String email, String purpose) {
        return api.post(EMAIL_CODES, ApiClient.body(Map.of("email", email, "purpose", purpose)));
    }

    private String codeFromMail(String email) {
        eventually(() -> !codesInMail(email).isEmpty());
        return codesInMail(email).getLast();
    }

    private List<String> codesInMail(String email) {
        return mailGateway.sentTo(email).stream()
                .map(MailMessage::body)
                .map(CODE_IN_MAIL::matcher)
                .filter(Matcher::find)
                .map(m -> m.group(1))
                .toList();
    }

    private static String verifyBody(String email, String code) {
        return ApiClient.body(Map.of("email", email, "code", code));
    }

    private static String resetBody(String email, String code, String newPassword) {
        return ApiClient.body(Map.of("email", email, "code", code, "newPassword", newPassword));
    }
}
