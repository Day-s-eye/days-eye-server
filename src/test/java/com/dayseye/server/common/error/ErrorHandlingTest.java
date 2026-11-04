package com.dayseye.server.common.error;

import static org.assertj.core.api.Assertions.assertThat;

import com.dayseye.server.IntegrationTest;
import com.dayseye.server.common.security.JwtProvider;
import com.dayseye.server.support.ApiClient;
import com.dayseye.server.support.TestUsers;
import com.dayseye.server.user.domain.ApprovalStatus;
import com.dayseye.server.user.domain.UserRole;
import java.net.http.HttpResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.env.Environment;
import org.springframework.jdbc.core.JdbcTemplate;

/** 실패 응답이 어디서 나든 { code, message, fields } 한 가지 모양인지 (명세 공통 규칙 6) */
@IntegrationTest
class ErrorHandlingTest {

    @Autowired
    Environment environment;
    @Autowired
    JdbcTemplate jdbc;
    @Autowired
    JwtProvider jwtProvider;

    ApiClient api;
    String token;

    @BeforeEach
    void setUp() {
        api = new ApiClient(environment);
        token = jwtProvider.issueAccessToken(TestUsers.insert(jdbc, ApprovalStatus.APPROVED, UserRole.PRODUCER));
    }

    @Test
    void 없는_경로는_404_NOT_FOUND() {
        HttpResponse<String> response = api.get("/api/v1/no-such-path", token);

        assertThat(response.statusCode()).isEqualTo(404);
        assertThat(response.body()).isEqualTo(
                "{\"code\":\"NOT_FOUND\",\"message\":\"요청한 대상을 찾을 수 없습니다\",\"fields\":[]}");
    }

    @Test
    void 정의되지_않은_메서드도_404_NOT_FOUND() {
        HttpResponse<String> response = api.send("DELETE", "/api/v1/test-support/me", null, token);

        assertThat(response.statusCode()).isEqualTo(404);
        assertThat(response.body()).contains("\"code\":\"NOT_FOUND\"");
    }

    @Test
    void 로그인하지_않으면_없는_경로도_401() {
        HttpResponse<String> response = api.get("/api/v1/no-such-path");

        assertThat(response.statusCode()).isEqualTo(401);
        assertThat(response.body()).contains("\"code\":\"UNAUTHORIZED\"");
    }

    @Test
    void 입력_검증_오류는_항목별_사유를_fields에_담는다() {
        HttpResponse<String> response = api.send("POST", "/api/v1/test-support/validate",
                "{\"name\":\"\",\"email\":\"not-email\"}", token);

        assertThat(response.statusCode()).isEqualTo(400);
        assertThat(response.body())
                .contains("\"code\":\"INVALID_INPUT\"", "\"message\":\"입력값이 올바르지 않습니다\"")
                .contains("{\"field\":\"name\",\"reason\":\"필수 입력입니다\"}")
                .contains("{\"field\":\"email\",\"reason\":\"이메일 형식이 아닙니다\"}");
    }

    @Test
    void JSON_형식이_틀리면_400_INVALID_INPUT() {
        HttpResponse<String> response = api.send("POST", "/api/v1/test-support/validate", "{not json", token);

        assertThat(response.statusCode()).isEqualTo(400);
        assertThat(response.body()).contains("\"code\":\"INVALID_INPUT\"", "\"fields\":[]");
    }

    @Test
    void 업무_규칙_오류는_오류_코드의_상태와_메시지로_응답한다() {
        HttpResponse<String> response = api.get("/api/v1/test-support/business-error", token);

        assertThat(response.statusCode()).isEqualTo(404);
        assertThat(response.body()).isEqualTo(
                "{\"code\":\"PROJECT_NOT_FOUND\",\"message\":\"프로젝트를 찾을 수 없습니다\",\"fields\":[]}");
    }

    @Test
    void 예상하지_못한_오류는_500_INTERNAL_ERROR이고_내부_내용을_드러내지_않는다() {
        HttpResponse<String> response = api.get("/api/v1/test-support/unexpected-error", token);

        assertThat(response.statusCode()).isEqualTo(500);
        assertThat(response.body())
                .isEqualTo("{\"code\":\"INTERNAL_ERROR\",\"message\":\"일시적인 오류가 발생했습니다\",\"fields\":[]}");
    }
}
