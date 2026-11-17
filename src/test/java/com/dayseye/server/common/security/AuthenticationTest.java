package com.dayseye.server.common.security;

import static org.assertj.core.api.Assertions.assertThat;

import com.dayseye.server.IntegrationTest;
import com.dayseye.server.support.ApiClient;
import com.dayseye.server.support.TestUsers;
import com.dayseye.server.user.domain.ApprovalStatus;
import com.dayseye.server.user.domain.UserRole;
import java.net.http.HttpResponse;
import java.time.Clock;
import java.time.Duration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.env.Environment;
import org.springframework.jdbc.core.JdbcTemplate;

/** 토큰 → 사용자 확인 → 승인 게이트 → 역할 검사가 명세의 오류 코드로 응답하는지 (실제 HTTP 요청) */
@IntegrationTest
class AuthenticationTest {

    private static final String ME = "/api/v1/test-support/me";
    private static final String PRODUCER_ONLY = "/api/v1/test-support/producer-only";

    @Autowired
    Environment environment;
    @Autowired
    JdbcTemplate jdbc;
    @Autowired
    JwtProvider jwtProvider;
    @Autowired
    JwtProperties jwtProperties;
    @Autowired
    Clock clock;

    ApiClient api;

    @BeforeEach
    void setUp() {
        api = new ApiClient(environment);
    }

    @Test
    void 토큰이_없으면_401_UNAUTHORIZED() {
        assertError(api.get(ME), 401, "UNAUTHORIZED");
    }

    @Test
    void 만료된_토큰은_401_TOKEN_EXPIRED() {
        long userId = TestUsers.insert(jdbc, ApprovalStatus.APPROVED, UserRole.PRODUCER);
        JwtProvider issuedLongAgo = new JwtProvider(jwtProperties, Clock.offset(clock, Duration.ofMinutes(-31)));

        assertError(api.get(ME, issuedLongAgo.issueAccessToken(userId)), 401, "TOKEN_EXPIRED");
    }

    @Test
    void 위조된_토큰은_401_TOKEN_INVALID() {
        String token = jwtProvider.issueAccessToken(TestUsers.insert(jdbc, ApprovalStatus.APPROVED, UserRole.PRODUCER));

        assertError(api.get(ME, token.substring(0, token.length() - 2) + "xx"), 401, "TOKEN_INVALID");
    }

    @Test
    void 없는_사용자의_토큰은_401_TOKEN_INVALID() {
        assertError(api.get(ME, jwtProvider.issueAccessToken(999_999_999L)), 401, "TOKEN_INVALID");
    }

    @Test
    void 승인된_사용자는_통과하고_사용자_정보를_쓸_수_있다() {
        long userId = TestUsers.insert(jdbc, ApprovalStatus.APPROVED, UserRole.PRODUCER);

        HttpResponse<String> response = api.get(ME, jwtProvider.issueAccessToken(userId));

        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.body()).contains("\"userId\":" + userId, "\"approvalStatus\":\"APPROVED\"", "\"role\":\"PRODUCER\"");
        assertThat(response.headers().firstValue("Cache-Control")).hasValueSatisfying(v -> assertThat(v).contains("no-store"));
    }

    @Test
    void 승인_대기_사용자는_403_NOT_APPROVED() {
        String token = jwtProvider.issueAccessToken(TestUsers.insert(jdbc, ApprovalStatus.PENDING, null));

        assertError(api.get(ME, token), 403, "NOT_APPROVED");
    }

    @Test
    void 반려된_사용자는_403_ACCOUNT_REJECTED() {
        String token = jwtProvider.issueAccessToken(TestUsers.insert(jdbc, ApprovalStatus.REJECTED, null));

        assertError(api.get(ME, token), 403, "ACCOUNT_REJECTED");
    }

    @Test
    void 역할이_맞지_않으면_403_FORBIDDEN() {
        String producer = jwtProvider.issueAccessToken(TestUsers.insert(jdbc, ApprovalStatus.APPROVED, UserRole.PRODUCER));
        String reviewer = jwtProvider.issueAccessToken(TestUsers.insert(jdbc, ApprovalStatus.APPROVED, UserRole.FINAL_REVIEWER));

        assertThat(api.get(PRODUCER_ONLY, producer).statusCode()).isEqualTo(200);
        assertError(api.get(PRODUCER_ONLY, reviewer), 403, "FORBIDDEN");
    }

    @Test
    void 공개_경로는_만료된_토큰이_와도_무시한다() {
        long userId = TestUsers.insert(jdbc, ApprovalStatus.APPROVED, UserRole.PRODUCER);
        String expired = new JwtProvider(jwtProperties, Clock.offset(clock, Duration.ofMinutes(-31))).issueAccessToken(userId);

        assertThat(api.get("/api/v1/health", expired).statusCode()).isEqualTo(200);
    }

    private static void assertError(HttpResponse<String> response, int status, String code) {
        assertThat(response.statusCode()).isEqualTo(status);
        assertThat(response.body()).contains("\"code\":\"" + code + "\"", "\"fields\":[]");
    }
}
