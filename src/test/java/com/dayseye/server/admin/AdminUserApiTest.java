package com.dayseye.server.admin;

import static com.dayseye.server.support.ApiAssertions.assertError;
import static com.dayseye.server.support.ApiAssertions.eventually;
import static org.assertj.core.api.Assertions.assertThat;

import com.dayseye.server.IntegrationTest;
import com.dayseye.server.support.ApiClient;
import com.dayseye.server.support.Concurrent;
import com.dayseye.server.support.FakeMailGateway;
import com.dayseye.server.support.TestAccounts;
import com.dayseye.server.support.TestAccounts.Account;
import com.dayseye.server.support.TestProjects;
import com.dayseye.server.support.TestProjects.LoggedIn;
import com.dayseye.server.user.domain.UserRole;
import java.net.http.HttpResponse;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.env.Environment;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.JsonNode;

/** GET /admin/users, POST /admin/users/{userId}/approve, POST /admin/users/{userId}/reject */
@IntegrationTest
class AdminUserApiTest {

    private static final String USERS = "/api/v1/admin/users";

    @Autowired
    Environment environment;
    @Autowired
    JdbcTemplate jdbc;
    @Autowired
    FakeMailGateway mailGateway;

    ApiClient api;
    LoggedIn admin;

    @BeforeEach
    void setUp() {
        api = new ApiClient(environment);
        admin = TestProjects.user(api, jdbc, UserRole.ADMIN);
    }

    @Test
    void 기본은_승인_대기만_가입_순으로_보여준다() {
        String marker = TestAccounts.newLoginId();
        Account first = TestAccounts.signUp(api, "대기 " + marker);
        Account second = TestAccounts.signUp(api, "대기 " + marker);
        Account approved = TestAccounts.signUp(api, "대기 " + marker);
        TestAccounts.approve(jdbc, approved.userId(), UserRole.PRODUCER);

        JsonNode page = list("?q=" + marker);

        assertThat(ids(page)).containsExactly(first.userId(), second.userId());
        JsonNode item = page.get("items").get(0);
        assertThat(item.get("loginId").asString()).isEqualTo(first.loginId());
        assertThat(item.get("approvalStatus").asString()).isEqualTo("PENDING");
        assertThat(item.get("socialProviders").size()).isZero();
        assertThat(item.get("processedBy").isNull()).isTrue();
        assertThat(item.propertyNames()).containsExactlyInAnyOrder("id", "name", "email", "org", "approvalStatus", "role",
                "loginId", "socialProviders", "processedBy", "processedAt", "rejectReason", "createdAt");
        assertThat(ids(list("?q=" + marker + "&approvalStatus=APPROVED"))).containsExactly(approved.userId());
    }

    @Test
    void 승인하면_역할과_소속이_정해지고_결과_메일을_보내며_바로_제작_담당자로_쓸_수_있다() {
        Account account = TestAccounts.signUp(api);
        String accessToken = TestAccounts.loginOk(api, account).get("accessToken").asString();
        assertError(api.send("POST", TestProjects.PROJECTS, ApiClient.body(Map.of("name", "n", "bookTitle", "b")), accessToken),
                403, "NOT_APPROVED");

        HttpResponse<String> response = approve(account.userId(), Map.of("role", "PRODUCER", "org", "강서점자도서관"));

        assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
        JsonNode user = ApiClient.json(response);
        assertThat(user.get("approvalStatus").asString()).isEqualTo("APPROVED");
        assertThat(user.get("role").asString()).isEqualTo("PRODUCER");
        assertThat(user.get("org").asString()).isEqualTo("강서점자도서관");
        assertThat(user.get("processedBy").get("id").asLong()).isEqualTo(admin.userId());
        assertThat(user.get("processedAt").asString()).endsWith("+09:00");
        eventually(() -> mailGateway.sentTo(account.email()).stream().anyMatch(m -> m.subject().contains("가입이 승인되었습니다")));
        // 역할은 요청마다 DB에서 읽으므로 이미 받은 토큰으로도 바로 쓸 수 있다
        assertThat(api.send("POST", TestProjects.PROJECTS, ApiClient.body(Map.of("name", "n", "bookTitle", "b")), accessToken)
                .statusCode()).isEqualTo(201);
    }

    @Test
    void 반려하면_사유를_남기고_리프레시_토큰을_폐기하며_이후_모든_인증_API가_403() {
        Account account = TestAccounts.signUp(api);
        JsonNode tokens = TestAccounts.loginOk(api, account);

        HttpResponse<String> response = reject(account.userId(), Map.of("reason", "소속 기관을 확인할 수 없습니다"));

        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(ApiClient.json(response).get("rejectReason").asString()).isEqualTo("소속 기관을 확인할 수 없습니다");
        assertThat(ApiClient.json(response).get("approvalStatus").asString()).isEqualTo("REJECTED");
        assertError(api.post("/api/v1/auth/refresh", ApiClient.body(Map.of("refreshToken", tokens.get("refreshToken").asString()))),
                401, "REFRESH_TOKEN_INVALID");
        assertError(api.get("/api/v1/users/me", tokens.get("accessToken").asString()), 403, "ACCOUNT_REJECTED");
        eventually(() -> mailGateway.sentTo(account.email()).stream()
                .anyMatch(m -> m.subject().contains("가입이 반려되었습니다") && m.body().contains("소속 기관을 확인할 수 없습니다")));
    }

    @Test
    void 이미_처리된_사용자는_409_없는_사용자는_404() {
        Account account = TestAccounts.signUp(api);
        assertThat(approve(account.userId(), Map.of("role", "PRODUCER", "org", "도서관")).statusCode()).isEqualTo(200);

        assertError(approve(account.userId(), Map.of("role", "ADMIN", "org", "도서관")), 409, "ALREADY_PROCESSED");
        assertError(reject(account.userId(), Map.of("reason", "x")), 409, "ALREADY_PROCESSED");
        assertError(approve(99_999_999L, Map.of("role", "PRODUCER", "org", "도서관")), 404, "USER_NOT_FOUND");
        assertThat(jdbc.queryForObject("SELECT role FROM users WHERE id = ?", String.class, account.userId()))
                .isEqualTo("PRODUCER");
    }

    @Test
    void 관장_역할은_없어져서_400() {
        Account account = TestAccounts.signUp(api);

        assertError(approve(account.userId(), Map.of("role", "FINAL_REVIEWER", "org", "도서관")), 400, "INVALID_INPUT");
        assertThat(jdbc.queryForObject("SELECT approval_status FROM users WHERE id = ?", String.class, account.userId()))
                .isEqualTo("PENDING");
    }

    @Test
    void 정의되지_않은_필드와_잘못된_값은_400() {
        Account account = TestAccounts.signUp(api);

        assertFields(approve(account.userId(), Map.of("role", "PRODUCER", "org", "도서관", "approvalStatus", "APPROVED")),
                "approvalStatus");
        assertFields(approve(account.userId(), Map.of("role", "BOSS", "org", "도서관")), "role");
        assertFields(approve(account.userId(), Map.of("role", "PRODUCER", "org", " ")), "org");
        assertFields(reject(account.userId(), Map.of()), "reason");
        assertFields(reject(account.userId(), Map.of("reason", "x", "notify", false)), "notify");
        assertThat(jdbc.queryForObject("SELECT approval_status FROM users WHERE id = ?", String.class, account.userId()))
                .isEqualTo("PENDING");
    }

    @Test
    void 관리자만_쓸_수_있다() {
        LoggedIn producer = TestProjects.user(api, jdbc, UserRole.PRODUCER);
        Account account = TestAccounts.signUp(api);

        assertError(api.get(USERS, producer.accessToken()), 403, "FORBIDDEN");
        assertError(api.send("POST", USERS + "/" + account.userId() + "/approve",
                ApiClient.body(Map.of("role", "ADMIN", "org", "x")), producer.accessToken()), 403, "FORBIDDEN");
    }

    @Test
    void 관리자_여럿이_동시에_승인_반려해도_하나만_반영되고_메일도_한_번() throws Exception {
        Account account = TestAccounts.signUp(api);
        AtomicInteger turn = new AtomicInteger();

        List<Integer> statuses = Concurrent.run(4, () -> turn.getAndIncrement() % 2 == 0
                ? approve(account.userId(), Map.of("role", "PRODUCER", "org", "도서관")).statusCode()
                : reject(account.userId(), Map.of("reason", "중복 신청")).statusCode());

        assertThat(statuses).containsOnlyOnce(200).containsOnly(200, 409);
        eventually(() -> jdbc.queryForObject(
                "SELECT COUNT(*) FROM notification_logs WHERE type = 'APPROVAL_RESULT' AND user_id = ? AND status = 'SENT'",
                Integer.class, account.userId()) == 1);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM notification_logs WHERE type = 'APPROVAL_RESULT' AND user_id = ?",
                Integer.class, account.userId())).isOne();
    }

    private JsonNode list(String query) {
        HttpResponse<String> response = api.get(USERS + query, admin.accessToken());
        assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
        return ApiClient.json(response);
    }

    private HttpResponse<String> approve(long userId, Map<String, ?> body) {
        return api.send("POST", USERS + "/" + userId + "/approve", ApiClient.body(body), admin.accessToken());
    }

    private HttpResponse<String> reject(long userId, Map<String, ?> body) {
        return api.send("POST", USERS + "/" + userId + "/reject", ApiClient.body(body), admin.accessToken());
    }

    private static List<Long> ids(JsonNode page) {
        List<Long> ids = new ArrayList<>();
        page.get("items").forEach(item -> ids.add(item.get("id").asLong()));
        return ids;
    }

    private static void assertFields(HttpResponse<String> response, String field) {
        JsonNode error = assertError(response, 400, "INVALID_INPUT");
        assertThat(error.get("fields").get(0).get("field").asString()).isEqualTo(field);
    }
}
