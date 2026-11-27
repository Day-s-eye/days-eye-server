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
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.env.Environment;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.JsonNode;

/** DELETE /users/me: 본인 확인, 진행 중 책 삭제·완료 책 보존, 계정 익명화, 마지막 관리자 */
@IntegrationTest
class WithdrawalApiTest {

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
    void 진행_중인_책은_지우고_완료된_책은_남기며_계정은_익명으로_바꾼다() {
        Account account = TestAccounts.signUp(api);
        TestAccounts.approve(jdbc, account.userId(), UserRole.PRODUCER);
        JsonNode tokens = TestAccounts.loginOk(api, account);
        LoggedIn owner = new LoggedIn(account.userId(), tokens.get("accessToken").asString());
        long mixed = TestProjects.create(api, owner, "섞임");
        long capturing = TestProjects.addBook(api, owner, mixed, "진행 중");
        long completed = TestProjects.addBook(api, owner, mixed, "완료");
        TestProjects.setStatus(jdbc, completed, "COMPLETED");
        long job = TestProjects.insertBookJob(jdbc, capturing, "METADATA", "PENDING", null, 0);
        long onlyCapturing = TestProjects.create(api, owner, "진행 중만");
        TestProjects.addBook(api, owner, onlyCapturing, "1권");
        long empty = TestProjects.create(api, owner, "빈 프로젝트");
        jdbc.update("INSERT INTO notification_logs (type, user_id, email, book_id, status) VALUES ('BUILD_DONE', ?, ?, ?, 'SENT')",
                account.userId(), account.email(), completed);
        jdbc.update("INSERT INTO notification_logs (type, user_id, email, book_id, status) VALUES ('BUILD_DONE', ?, ?, ?, 'PENDING')",
                account.userId(), account.email(), completed);
        jdbc.update("""
                INSERT INTO email_codes (email, purpose, code_hash, expires_at)
                VALUES (?, 'RESET_PW', REPEAT('a', 64), UTC_TIMESTAMP() + INTERVAL 10 MINUTE)
                """, account.email());

        HttpResponse<String> response = withdraw(owner.accessToken(), TestAccounts.PASSWORD);

        assertThat(response.statusCode()).as(response.body()).isEqualTo(204);
        // 책·프로젝트
        assertThat(jdbc.queryForObject("SELECT deleted_at FROM books WHERE id = ?", Object.class, capturing)).isNotNull();
        assertThat(jdbc.queryForObject("SELECT deleted_at FROM books WHERE id = ?", Object.class, completed)).isNull();
        assertThat(jdbc.queryForObject("SELECT status FROM jobs WHERE id = ?", String.class, job)).isEqualTo("CANCELED");
        assertThat(jdbc.queryForObject("SELECT deleted_at FROM projects WHERE id = ?", Object.class, mixed)).isNull();
        assertThat(jdbc.queryForObject("SELECT deleted_at FROM projects WHERE id = ?", Object.class, onlyCapturing)).isNotNull();
        assertThat(jdbc.queryForObject("SELECT deleted_at FROM projects WHERE id = ?", Object.class, empty)).isNotNull();
        // 계정
        Map<String, Object> user = jdbc.queryForMap("SELECT name, email, org, withdrawn_at FROM users WHERE id = ?", account.userId());
        assertThat(user).containsEntry("name", "탈퇴한 사용자")
                .containsEntry("email", "withdrawn-" + account.userId() + "@deleted.invalid")
                .containsEntry("org", null);
        assertThat(user.get("withdrawn_at")).isNotNull();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM local_credentials WHERE user_id = ?", Integer.class, account.userId())).isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM email_codes WHERE email = ?", Integer.class, account.email())).isZero();
        assertThat(jdbc.queryForList("SELECT email FROM notification_logs WHERE user_id = ?", String.class, account.userId()))
                .containsOnly("withdrawn-" + account.userId() + "@deleted.invalid");
        assertThat(jdbc.queryForList("SELECT status FROM notification_logs WHERE user_id = ? ORDER BY id", String.class,
                account.userId())).containsExactly("SENT", "FAILED");
        // 로그인·토큰
        assertError(api.get(ME, owner.accessToken()), 401, "UNAUTHORIZED");
        assertError(TestAccounts.login(api, account.loginId(), TestAccounts.PASSWORD), 401, "INVALID_CREDENTIALS");
        assertError(api.post("/api/v1/auth/refresh", ApiClient.body(Map.of("refreshToken", tokens.get("refreshToken").asString()))),
                401, "REFRESH_TOKEN_INVALID");
        // 완료된 책은 관리자가 계속 본다 (주인 이름은 익명)
        LoggedIn admin = TestProjects.user(api, jdbc, UserRole.ADMIN);
        JsonNode kept = ApiClient.json(api.get(TestProjects.BOOKS + "/" + completed, admin.accessToken()));
        assertThat(kept.get("status").asString()).isEqualTo("COMPLETED");
        assertThat(kept.get("owner").get("name").asString()).isEqualTo("탈퇴한 사용자");
        assertError(api.get(TestProjects.BOOKS + "/" + capturing, admin.accessToken()), 404, "BOOK_NOT_FOUND");
    }

    @Test
    void 탈퇴한_아이디와_이메일로_바로_다시_가입할_수_있다() {
        Account account = TestAccounts.signUp(api);
        String token = TestAccounts.loginOk(api, account).get("accessToken").asString();
        assertThat(withdraw(token, TestAccounts.PASSWORD).statusCode()).isEqualTo(204);

        HttpResponse<String> again = api.post(TestAccounts.SIGNUP,
                TestAccounts.signupBody(account.loginId(), account.email(), TestAccounts.PASSWORD));

        assertThat(again.statusCode()).as(again.body()).isEqualTo(201);
        JsonNode created = ApiClient.json(again);
        assertThat(created.get("id").asLong()).isNotEqualTo(account.userId());
        assertThat(created.get("approvalStatus").asString()).isEqualTo("PENDING");
    }

    @Test
    void 미승인_사용자도_탈퇴할_수_있고_반려된_사용자는_403() {
        Account pending = TestAccounts.signUp(api);
        String pendingToken = TestAccounts.loginOk(api, pending).get("accessToken").asString();
        Account rejected = TestAccounts.signUp(api);
        String rejectedToken = TestAccounts.loginOk(api, rejected).get("accessToken").asString();
        TestAccounts.reject(jdbc, rejected.userId());

        assertThat(withdraw(pendingToken, TestAccounts.PASSWORD).statusCode()).isEqualTo(204);
        assertError(withdraw(rejectedToken, TestAccounts.PASSWORD), 403, "ACCOUNT_REJECTED");
    }

    @Test
    void 비밀번호가_틀리면_400이고_로그인_실패와_합산해_다섯_번째부터_423() {
        Account account = TestAccounts.signUp(api);
        String token = TestAccounts.loginOk(api, account).get("accessToken").asString();

        assertFieldError(withdraw(token, "Wrong1234!"), "CURRENT_PASSWORD_MISMATCH", "password");
        for (int i = 0; i < 3; i++) {
            TestAccounts.login(api, account.loginId(), "Wrong1234!");
        }
        assertError(withdraw(token, "Wrong1234!"), 423, "ACCOUNT_LOCKED");
        assertError(withdraw(token, TestAccounts.PASSWORD), 423, "ACCOUNT_LOCKED");
        assertThat(jdbc.queryForObject("SELECT withdrawn_at FROM users WHERE id = ?", Object.class, account.userId())).isNull();
    }

    @Test
    void 비밀번호가_없거나_정의되지_않은_필드는_400() {
        Account account = TestAccounts.signUp(api);
        String token = TestAccounts.loginOk(api, account).get("accessToken").asString();

        assertFieldError(api.send("DELETE", ME, "{}", token), "INVALID_INPUT", "password");
        assertFieldError(api.send("DELETE", ME, ApiClient.body(Map.of("password", TestAccounts.PASSWORD, "reason", "x")), token),
                "INVALID_INPUT", "reason");
        assertError(api.send("DELETE", ME, null, null), 401, "UNAUTHORIZED");
    }

    @Test
    void 승인된_관리자가_본인뿐이면_409_LAST_ADMIN() {
        LoggedIn me = TestProjects.user(api, jdbc, UserRole.ADMIN);
        // 이 테스트 동안만 다른 관리자를 제작 담당자로 내려 두고 끝나면 되돌린다 (다른 테스트와 같은 DB)
        List<Long> others = jdbc.queryForList("""
                SELECT id FROM users WHERE role = 'ADMIN' AND approval_status = 'APPROVED' AND withdrawn_at IS NULL AND id <> ?
                """, Long.class, me.userId());
        try {
            others.forEach(id -> jdbc.update("UPDATE users SET role = 'PRODUCER' WHERE id = ?", id));

            assertError(withdraw(me.accessToken(), TestAccounts.PASSWORD), 409, "LAST_ADMIN");
            assertThat(jdbc.queryForObject("SELECT withdrawn_at FROM users WHERE id = ?", Object.class, me.userId())).isNull();
        } finally {
            others.forEach(id -> jdbc.update("UPDATE users SET role = 'ADMIN' WHERE id = ?", id));
        }
        assertThat(withdraw(me.accessToken(), TestAccounts.PASSWORD).statusCode()).isEqualTo(204);
    }

    @Test
    void 탈퇴한_사용자는_관리자가_승인할_수_없다() {
        Account account = TestAccounts.signUp(api);
        String token = TestAccounts.loginOk(api, account).get("accessToken").asString();
        assertThat(withdraw(token, TestAccounts.PASSWORD).statusCode()).isEqualTo(204);
        LoggedIn admin = TestProjects.user(api, jdbc, UserRole.ADMIN);

        assertError(api.send("POST", "/api/v1/admin/users/" + account.userId() + "/approve",
                ApiClient.body(Map.of("role", "PRODUCER", "org", "기관")), admin.accessToken()), 404, "USER_NOT_FOUND");
        JsonNode pendingList = ApiClient.json(api.get("/api/v1/admin/users?q=" + account.userId(), admin.accessToken()));
        assertThat(pendingList.get("items")).noneMatch(u -> u.get("id").asLong() == account.userId());
    }

    private HttpResponse<String> withdraw(String token, String password) {
        return api.send("DELETE", ME, ApiClient.body(Map.of("password", password)), token);
    }
}
