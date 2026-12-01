package com.dayseye.server.admin;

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
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.env.Environment;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.JsonNode;

/** PUT /admin/users/{userId}/role, GET /admin/users?role= */
@IntegrationTest
class AdminRoleApiTest {

    private static final String USERS = "/api/v1/admin/users";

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
    void 제작_담당자를_관리자로_올리면_다음_요청부터_관리자_API를_쓴다() {
        LoggedIn producer = TestProjects.user(api, jdbc, UserRole.PRODUCER);
        assertError(api.get(USERS, producer.accessToken()), 403, "FORBIDDEN");

        HttpResponse<String> response = changeRole(producer.userId(), "ADMIN");

        assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
        JsonNode user = ApiClient.json(response);
        assertThat(user.get("id").asLong()).isEqualTo(producer.userId());
        assertThat(user.get("role").asString()).isEqualTo("ADMIN");
        assertThat(user.get("approvalStatus").asString()).isEqualTo("APPROVED");
        assertThat(api.get(USERS, producer.accessToken()).statusCode()).isEqualTo(200);
        assertError(api.send("POST", TestProjects.PROJECTS, ApiClient.body(Map.of("name", "n")), producer.accessToken()),
                403, "FORBIDDEN");
    }

    @Test
    void 관리자를_제작_담당자로_내리고_같은_역할이면_그대로_200() {
        LoggedIn other = TestProjects.user(api, jdbc, UserRole.ADMIN);

        assertThat(ApiClient.json(changeRole(other.userId(), "PRODUCER")).get("role").asString()).isEqualTo("PRODUCER");
        assertError(api.get(USERS, other.accessToken()), 403, "FORBIDDEN");
        HttpResponse<String> same = changeRole(other.userId(), "PRODUCER");
        assertThat(same.statusCode()).isEqualTo(200);
        assertThat(ApiClient.json(same).get("role").asString()).isEqualTo("PRODUCER");
    }

    @Test
    void 완료되지_않은_책이_있는_제작_담당자는_관리자로_올릴_수_없다() {
        LoggedIn producer = TestProjects.user(api, jdbc, UserRole.PRODUCER);
        long bookId = TestProjects.book(api, producer, "진행 중");

        JsonNode error = assertError(changeRole(producer.userId(), "ADMIN"), 409, "INVALID_STATE");
        assertThat(error.get("fields").get(0).get("field").asString()).isEqualTo("role");
        assertThat(jdbc.queryForObject("SELECT role FROM users WHERE id = ?", String.class, producer.userId())).isEqualTo("PRODUCER");

        // 책을 마치면 올릴 수 있다 (완료된 책은 도서관 자산으로 남는다)
        TestProjects.setStatus(jdbc, bookId, "COMPLETED");
        assertThat(changeRole(producer.userId(), "ADMIN").statusCode()).isEqualTo(200);
    }

    @Test
    void 승인되지_않은_사용자는_409_없거나_탈퇴한_사용자는_404() {
        Account pending = TestAccounts.signUp(api);
        Account rejected = TestAccounts.signUp(api);
        TestAccounts.reject(jdbc, rejected.userId());
        Account withdrawn = TestAccounts.signUp(api);
        jdbc.update("UPDATE users SET withdrawn_at = UTC_TIMESTAMP() WHERE id = ?", withdrawn.userId());

        assertThat(assertError(changeRole(pending.userId(), "PRODUCER"), 409, "INVALID_STATE")
                .get("fields").get(0).get("field").asString()).isEqualTo("userId");
        assertError(changeRole(rejected.userId(), "ADMIN"), 409, "INVALID_STATE");
        assertError(changeRole(withdrawn.userId(), "PRODUCER"), 404, "USER_NOT_FOUND");
        assertError(changeRole(999_999_999L, "PRODUCER"), 404, "USER_NOT_FOUND");
    }

    @Test
    void 역할이_없거나_틀리거나_정의되지_않은_필드는_400_관리자가_아니면_403() {
        LoggedIn producer = TestProjects.user(api, jdbc, UserRole.PRODUCER);
        String path = USERS + "/" + producer.userId() + "/role";

        assertFieldError(api.send("PUT", path, "{}", admin.accessToken()), "INVALID_INPUT", "role");
        assertError(api.send("PUT", path, "{\"role\":\"FINAL_REVIEWER\"}", admin.accessToken()), 400, "INVALID_INPUT");
        assertFieldError(api.send("PUT", path, "{\"role\":\"ADMIN\",\"org\":\"x\"}", admin.accessToken()), "INVALID_INPUT", "org");
        assertError(api.send("PUT", path, "{\"role\":\"ADMIN\"}", producer.accessToken()), 403, "FORBIDDEN");
    }

    @Test
    void 승인된_관리자가_한_명뿐이면_본인을_내릴_수_없다() {
        // 이 테스트 동안만 다른 관리자를 제작 담당자로 내려 두고 끝나면 되돌린다 (다른 테스트와 같은 DB)
        List<Long> others = jdbc.queryForList("""
                SELECT id FROM users WHERE role = 'ADMIN' AND approval_status = 'APPROVED' AND withdrawn_at IS NULL AND id <> ?
                """, Long.class, admin.userId());
        try {
            others.forEach(id -> jdbc.update("UPDATE users SET role = 'PRODUCER' WHERE id = ?", id));

            assertError(changeRole(admin.userId(), "PRODUCER"), 409, "LAST_ADMIN");
            assertThat(jdbc.queryForObject("SELECT role FROM users WHERE id = ?", String.class, admin.userId())).isEqualTo("ADMIN");
        } finally {
            others.forEach(id -> jdbc.update("UPDATE users SET role = 'ADMIN' WHERE id = ?", id));
        }
        // 다른 관리자가 있으면 본인도 내릴 수 있다
        assertThat(changeRole(admin.userId(), "PRODUCER").statusCode()).isEqualTo(200);
    }

    @Test
    void 관리자_명단은_승인_상태와_역할로_거른다() {
        String marker = TestAccounts.newLoginId();
        Account producer = TestAccounts.signUp(api, "명단 " + marker);
        TestAccounts.approve(jdbc, producer.userId(), UserRole.PRODUCER);
        Account adminAccount = TestAccounts.signUp(api, "명단 " + marker);
        TestAccounts.approve(jdbc, adminAccount.userId(), UserRole.ADMIN);
        TestAccounts.signUp(api, "명단 " + marker);

        assertThat(ids("?approvalStatus=APPROVED&role=ADMIN&q=" + marker)).containsExactly(adminAccount.userId());
        assertThat(ids("?approvalStatus=APPROVED&role=PRODUCER&q=" + marker)).containsExactly(producer.userId());
        assertThat(ids("?approvalStatus=APPROVED&q=" + marker)).containsExactly(producer.userId(), adminAccount.userId());
        assertThat(ids("?role=ADMIN&q=" + marker)).isEmpty();
        assertError(api.get(USERS + "?role=FINAL_REVIEWER", admin.accessToken()), 400, "INVALID_INPUT");
    }

    private HttpResponse<String> changeRole(long userId, String role) {
        return api.send("PUT", USERS + "/" + userId + "/role", ApiClient.body(Map.of("role", role)), admin.accessToken());
    }

    private List<Long> ids(String query) {
        HttpResponse<String> response = api.get(USERS + query, admin.accessToken());
        assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
        List<Long> ids = new ArrayList<>();
        ApiClient.json(response).get("items").forEach(item -> ids.add(item.get("id").asLong()));
        return ids;
    }
}
