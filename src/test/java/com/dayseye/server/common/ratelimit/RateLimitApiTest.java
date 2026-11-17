package com.dayseye.server.common.ratelimit;

import static com.dayseye.server.support.ApiAssertions.assertError;
import static org.assertj.core.api.Assertions.assertThat;

import com.dayseye.server.IntegrationTest;
import com.dayseye.server.support.ApiClient;
import java.net.http.HttpResponse;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.env.Environment;

/** 비로그인 인증 API는 같은 IP에서 API마다 1분에 20회까지 (21번째부터 429) */
@IntegrationTest
class RateLimitApiTest {

    @Autowired
    Environment environment;

    @Test
    void 같은_IP에서_21번째_요청은_429이고_다른_IP와_다른_API는_영향_없다() {
        ApiClient api = new ApiClient(environment);
        Map<String, String> sameIp = Map.of("X-Forwarded-For", "198.51.100.7");
        String wrongLogin = ApiClient.body(Map.of("loginId", "nosuchuser", "password", "Wrong1234!"));

        for (int i = 0; i < 20; i++) {
            HttpResponse<String> response = api.send("POST", "/api/v1/auth/login", wrongLogin, null, sameIp);
            assertThat(response.statusCode()).isEqualTo(401);
        }
        assertError(api.send("POST", "/api/v1/auth/login", wrongLogin, null, sameIp), 429, "TOO_MANY_REQUESTS");
        // 입력이 틀린 요청도 센다 (본문을 읽기 전에 검사)
        assertError(api.send("POST", "/api/v1/auth/login", "{}", null, sameIp), 429, "TOO_MANY_REQUESTS");

        assertThat(api.send("POST", "/api/v1/auth/login", wrongLogin, null, Map.of("X-Forwarded-For", "198.51.100.8"))
                .statusCode()).isEqualTo(401);
        assertThat(api.send("POST", "/api/v1/auth/signup", "{}", null, sameIp).statusCode()).isEqualTo(400);
        // 토큰 재발급·로그아웃은 제한하지 않는다
        assertThat(api.send("POST", "/api/v1/auth/logout", ApiClient.body(Map.of("refreshToken", "x")), null, sameIp)
                .statusCode()).isEqualTo(204);
    }
}
