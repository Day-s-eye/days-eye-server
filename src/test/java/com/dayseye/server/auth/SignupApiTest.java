package com.dayseye.server.auth;

import static com.dayseye.server.support.ApiAssertions.assertError;
import static com.dayseye.server.support.ApiAssertions.eventually;
import static org.assertj.core.api.Assertions.assertThat;

import com.dayseye.server.IntegrationTest;
import com.dayseye.server.support.ApiClient;
import com.dayseye.server.support.Concurrent;
import com.dayseye.server.support.FakeMailGateway;
import com.dayseye.server.support.TestAccounts;
import com.dayseye.server.support.TestUsers;
import com.dayseye.server.user.domain.ApprovalStatus;
import com.dayseye.server.user.domain.UserRole;
import java.net.http.HttpResponse;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.env.Environment;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import tools.jackson.databind.JsonNode;

/** POST /auth/signup */
@IntegrationTest
class SignupApiTest {

    private static final String SEED_ADMIN_EMAIL = "admin@dayseye.local";

    @Autowired
    Environment environment;
    @Autowired
    JdbcTemplate jdbc;
    @Autowired
    PasswordEncoder passwordEncoder;
    @Autowired
    FakeMailGateway mailGateway;

    ApiClient api;

    @BeforeEach
    void setUp() {
        api = new ApiClient(environment);
    }

    @Test
    void 가입하면_승인_대기_사용자와_아이디_로그인_수단이_생긴다() {
        String loginId = TestAccounts.newLoginId();
        HttpResponse<String> response = api.post(TestAccounts.SIGNUP,
                TestAccounts.signupBody(loginId, loginId + "@test.local", "Passw0rd!"));

        assertThat(response.statusCode()).isEqualTo(201);
        JsonNode me = ApiClient.json(response);
        assertThat(me.get("loginId").asString()).isEqualTo(loginId);
        assertThat(me.get("name").asString()).isEqualTo("홍길동");
        assertThat(me.get("approvalStatus").asString()).isEqualTo("PENDING");
        assertThat(me.get("role").isNull()).isTrue();
        assertThat(me.get("org").isNull()).isTrue();
        assertThat(me.get("lastLoginAt").isNull()).isTrue();
        assertThat(me.get("socialProviders").isArray()).isTrue();
        assertThat(me.get("socialProviders").size()).isZero();
        assertThat(me.get("createdAt").asString()).endsWith("+09:00");

        long userId = me.get("id").asLong();
        Map<String, Object> user = jdbc.queryForMap("SELECT * FROM users WHERE id = ?", userId);
        assertThat(user.get("approval_status")).isEqualTo("PENDING");
        assertThat(user.get("terms_agreed_at")).isNotNull();
        String hash = jdbc.queryForObject("SELECT password_hash FROM local_credentials WHERE user_id = ?", String.class, userId);
        assertThat(hash).startsWith("$2a$10$").doesNotContain("Passw0rd!");
        assertThat(passwordEncoder.matches("Passw0rd!", hash)).isTrue();
    }

    @Test
    void 이메일은_앞뒤_공백을_지우고_소문자로_저장한다() {
        String loginId = TestAccounts.newLoginId();
        HttpResponse<String> response = api.post(TestAccounts.SIGNUP,
                TestAccounts.signupBody(loginId, "  " + loginId.toUpperCase() + "@Test.LOCAL ", "Passw0rd!"));

        assertThat(response.statusCode()).isEqualTo(201);
        assertThat(ApiClient.json(response).get("email").asString()).isEqualTo(loginId + "@test.local");
    }

    @Test
    void 승인된_관리자_전원에게_승인_요청_메일을_보낸다() {
        long approvedAdmin = TestUsers.insert(jdbc, ApprovalStatus.APPROVED, UserRole.ADMIN);
        long pendingUser = TestUsers.insert(jdbc, ApprovalStatus.PENDING, null);
        String approvedAdminEmail = emailOf(approvedAdmin);
        String pendingEmail = emailOf(pendingUser);

        TestAccounts.Account account = TestAccounts.signUp(api);

        eventually(() -> mailGateway.sentTo(approvedAdminEmail).stream()
                .anyMatch(m -> m.body().contains(account.loginId())));
        eventually(() -> mailGateway.sentTo(SEED_ADMIN_EMAIL).stream()
                .anyMatch(m -> m.body().contains(account.loginId())));
        assertThat(mailGateway.sentTo(pendingEmail)).isEmpty();
        assertThat(mailGateway.sentTo(approvedAdminEmail).getLast().subject()).contains("가입 승인 요청");
        assertThat(mailGateway.sentTo(approvedAdminEmail).getLast().body()).doesNotContain(account.password());

        Integer rows = jdbc.queryForObject("""
                SELECT COUNT(*) FROM notification_logs WHERE type = 'SIGNUP_REQUEST' AND user_id = ? AND email = ?
                """, Integer.class, approvedAdmin, approvedAdminEmail);
        assertThat(rows).isOne();
    }

    @Test
    void 이미_쓰는_아이디는_409_LOGIN_ID_DUPLICATE() {
        TestAccounts.Account existing = TestAccounts.signUp(api);

        JsonNode body = assertError(api.post(TestAccounts.SIGNUP,
                        TestAccounts.signupBody(existing.loginId(), TestAccounts.newLoginId() + "@test.local", "Passw0rd!")),
                409, "LOGIN_ID_DUPLICATE");
        assertThat(body.get("fields").get(0).get("field").asString()).isEqualTo("loginId");
    }

    @Test
    void 대소문자만_다른_이메일도_409_EMAIL_DUPLICATE() {
        TestAccounts.Account existing = TestAccounts.signUp(api);

        JsonNode body = assertError(api.post(TestAccounts.SIGNUP,
                        TestAccounts.signupBody(TestAccounts.newLoginId(), existing.email().toUpperCase(), "Passw0rd!")),
                409, "EMAIL_DUPLICATE");
        assertThat(body.get("fields").get(0).get("field").asString()).isEqualTo("email");
    }

    @Test
    void 입력_규칙에_맞지_않으면_400_INVALID_INPUT과_항목별_사유() {
        Map<String, Object> request = new HashMap<>();
        request.put("loginId", "Hong!");
        request.put("password", "password1");
        request.put("name", "");
        request.put("email", "not-an-email");
        request.put("agreeTerms", false);
        request.put("agreePrivacy", null);

        JsonNode body = assertError(api.post(TestAccounts.SIGNUP, ApiClient.body(request)), 400, "INVALID_INPUT");

        List<String> fields = new ArrayList<>();
        body.get("fields").forEach(f -> fields.add(f.get("field").asString()));
        assertThat(fields).containsExactlyInAnyOrder("loginId", "password", "name", "email", "agreeTerms", "agreePrivacy");
    }

    @Test
    void 비밀번호에_공백이나_한글이_있으면_400() {
        for (String password : List.of("Passw0rd! x", "Passw0rd!한글", "Pass0!")) {
            JsonNode body = assertError(api.post(TestAccounts.SIGNUP,
                            TestAccounts.signupBody(TestAccounts.newLoginId(), TestAccounts.newLoginId() + "@test.local", password)),
                    400, "INVALID_INPUT");
            assertThat(body.get("fields").get(0).get("field").asString()).isEqualTo("password");
            assertThat(body.get("fields").get(0).get("reason").asString()).isEqualTo("8~64자, 영문·숫자·특수문자 포함");
        }
    }

    @Test
    void 같은_아이디로_동시에_가입하면_하나만_성공한다() throws Exception {
        String loginId = TestAccounts.newLoginId();

        List<Integer> statuses = Concurrent.run(5, () -> api.post(TestAccounts.SIGNUP,
                TestAccounts.signupBody(loginId, TestAccounts.newLoginId() + "@test.local", "Passw0rd!")).statusCode());

        assertThat(statuses).containsOnlyOnce(201).containsOnly(201, 409);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM local_credentials WHERE login_id = ?", Integer.class, loginId))
                .isOne();
    }

    @Test
    void 같은_이메일로_동시에_가입하면_하나만_성공한다() throws Exception {
        String email = TestAccounts.newLoginId() + "@test.local";

        List<Integer> statuses = Concurrent.run(5, () -> api.post(TestAccounts.SIGNUP,
                TestAccounts.signupBody(TestAccounts.newLoginId(), email, "Passw0rd!")).statusCode());

        assertThat(statuses).containsOnlyOnce(201).containsOnly(201, 409);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM users WHERE email = ?", Integer.class, email)).isOne();
    }

    private String emailOf(long userId) {
        return jdbc.queryForObject("SELECT email FROM users WHERE id = ?", String.class, userId);
    }
}
