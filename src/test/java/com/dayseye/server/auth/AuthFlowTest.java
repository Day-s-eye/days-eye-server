package com.dayseye.server.auth;

import static com.dayseye.server.support.ApiAssertions.assertError;
import static org.assertj.core.api.Assertions.assertThat;

import com.dayseye.server.IntegrationTest;
import com.dayseye.server.support.ApiClient;
import com.dayseye.server.support.TestAccounts;
import java.net.http.HttpResponse;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.env.Environment;
import tools.jackson.databind.JsonNode;

/** 3단계 완료 기준: 가입 → 로그인 → 내 정보 → 토큰 재발급 → 로그아웃이 명세대로 (실제 HTTP 요청) */
@IntegrationTest
class AuthFlowTest {

    @Autowired
    Environment environment;

    @Test
    void 가입_로그인_내정보_토큰재발급_로그아웃() {
        ApiClient api = new ApiClient(environment);
        String loginId = TestAccounts.newLoginId();
        String email = loginId + "@test.local";

        // 1) 가입 → 201, 승인 대기
        HttpResponse<String> signup = api.post(TestAccounts.SIGNUP, TestAccounts.signupBody(loginId, email, "Passw0rd!"));
        assertThat(signup.statusCode()).isEqualTo(201);
        assertThat(ApiClient.json(signup).get("approvalStatus").asString()).isEqualTo("PENDING");

        // 2) 로그인 → 미승인도 토큰 발급
        JsonNode tokens = ApiClient.json(TestAccounts.login(api, loginId, "Passw0rd!"));
        String accessToken = tokens.get("accessToken").asString();
        String refreshToken = tokens.get("refreshToken").asString();
        assertThat(tokens.get("accessTokenExpiresIn").asLong()).isEqualTo(1800);
        assertThat(tokens.get("refreshTokenExpiresIn").asLong()).isEqualTo(1_209_600);

        // 3) 내 정보 → 승인 대기 화면용 정보
        HttpResponse<String> me = api.get("/api/v1/users/me", accessToken);
        assertThat(me.statusCode()).isEqualTo(200);
        assertThat(ApiClient.json(me).get("loginId").asString()).isEqualTo(loginId);
        assertThat(ApiClient.json(me).get("approvalStatus").asString()).isEqualTo("PENDING");

        // 4) 토큰 재발급 → 새 토큰 두 개, 예전 리프레시 토큰은 폐기
        HttpResponse<String> refreshed = api.post("/api/v1/auth/refresh", ApiClient.body(Map.of("refreshToken", refreshToken)));
        assertThat(refreshed.statusCode()).isEqualTo(200);
        String newRefreshToken = ApiClient.json(refreshed).get("refreshToken").asString();
        assertThat(newRefreshToken).isNotEqualTo(refreshToken);
        assertThat(api.get("/api/v1/users/me", ApiClient.json(refreshed).get("accessToken").asString()).statusCode())
                .isEqualTo(200);
        assertError(api.post("/api/v1/auth/refresh", ApiClient.body(Map.of("refreshToken", refreshToken))),
                401, "REFRESH_TOKEN_INVALID");

        // 5) 로그아웃 → 204, 그 토큰으로는 더 이상 재발급 불가
        assertThat(api.post("/api/v1/auth/logout", ApiClient.body(Map.of("refreshToken", newRefreshToken))).statusCode())
                .isEqualTo(204);
        assertError(api.post("/api/v1/auth/refresh", ApiClient.body(Map.of("refreshToken", newRefreshToken))),
                401, "REFRESH_TOKEN_INVALID");
    }
}
