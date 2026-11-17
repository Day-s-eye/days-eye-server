package com.dayseye.server.support;

import static org.assertj.core.api.Assertions.assertThat;

import com.dayseye.server.user.domain.UserRole;
import java.net.http.HttpResponse;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.JsonNode;

/** 가입 API로 테스트 계정을 만들고 로그인하는 도우미. 테스트끼리 겹치지 않게 아이디·이메일을 매번 새로 만든다 */
public final class TestAccounts {

    public static final String PASSWORD = "Passw0rd!";
    public static final String SIGNUP = "/api/v1/auth/signup";
    public static final String LOGIN = "/api/v1/auth/login";

    private TestAccounts() {
    }

    public record Account(long userId, String loginId, String email, String password) {
    }

    public static String newLoginId() {
        StringBuilder id = new StringBuilder("t");
        String chars = "abcdefghijklmnopqrstuvwxyz0123456789";
        for (int i = 0; i < 12; i++) {
            id.append(chars.charAt(ThreadLocalRandom.current().nextInt(chars.length())));
        }
        return id.toString();
    }

    public static String signupBody(String loginId, String email, String password) {
        return signupBody(loginId, email, password, "홍길동");
    }

    public static String signupBody(String loginId, String email, String password, String name) {
        return ApiClient.body(Map.of("loginId", loginId, "password", password, "name", name, "email", email,
                "agreeTerms", true, "agreePrivacy", true));
    }

    /** 가입 API로 승인 대기(PENDING) 계정을 만든다 */
    public static Account signUp(ApiClient api) {
        return signUp(api, "홍길동");
    }

    public static Account signUp(ApiClient api, String name) {
        String loginId = newLoginId();
        String email = loginId + "@test.local";
        HttpResponse<String> response = api.post(SIGNUP, signupBody(loginId, email, PASSWORD, name));
        assertThat(response.statusCode()).as(response.body()).isEqualTo(201);
        return new Account(ApiClient.json(response).get("id").asLong(), loginId, email, PASSWORD);
    }

    /** 승인 API는 6단계라 DB에서 바로 승인한다 */
    public static void approve(JdbcTemplate jdbc, long userId, UserRole role) {
        jdbc.update("UPDATE users SET approval_status = 'APPROVED', role = ?, processed_at = UTC_TIMESTAMP() WHERE id = ?",
                role.name(), userId);
    }

    public static void reject(JdbcTemplate jdbc, long userId) {
        jdbc.update("UPDATE users SET approval_status = 'REJECTED', processed_at = UTC_TIMESTAMP() WHERE id = ?", userId);
    }

    public static HttpResponse<String> login(ApiClient api, String loginId, String password) {
        return api.post(LOGIN, ApiClient.body(Map.of("loginId", loginId, "password", password)));
    }

    /** 로그인에 성공해야 하는 경우: TokenResponse를 돌려준다 */
    public static JsonNode loginOk(ApiClient api, Account account) {
        HttpResponse<String> response = login(api, account.loginId(), account.password());
        assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
        return ApiClient.json(response);
    }
}
