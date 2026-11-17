package com.dayseye.server.common.config;

import static org.assertj.core.api.Assertions.assertThat;

import com.dayseye.server.IntegrationTest;
import com.dayseye.server.support.ApiClient;
import java.net.http.HttpResponse;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.env.Environment;
import tools.jackson.databind.JsonNode;

/** 로컬 CORS(웹 개발 서버 주소만 허용)와 Swagger 서버 주소 (테스트는 local 프로필로 뜬다) */
@IntegrationTest
class CorsAndSwaggerTest {

    @Autowired
    Environment environment;

    @Test
    void 웹_개발_서버의_사전_요청은_로그인_없이_허용한다() {
        HttpResponse<String> response = new ApiClient(environment).send("OPTIONS", "/api/v1/projects", null, null, Map.of(
                "Origin", "http://localhost:5173",
                "Access-Control-Request-Method", "POST",
                "Access-Control-Request-Headers", "authorization,content-type"));

        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.headers().firstValue("Access-Control-Allow-Origin")).hasValue("http://localhost:5173");
        assertThat(response.headers().firstValue("Access-Control-Allow-Methods").orElse("")).contains("POST", "PATCH", "DELETE");
    }

    @Test
    void 허용하지_않은_주소의_사전_요청은_거절한다() {
        HttpResponse<String> response = new ApiClient(environment).send("OPTIONS", "/api/v1/projects", null, null, Map.of(
                "Origin", "https://evil.example.com",
                "Access-Control-Request-Method", "POST"));

        assertThat(response.statusCode()).isEqualTo(403);
        assertThat(response.headers().firstValue("Access-Control-Allow-Origin")).isEmpty();
    }

    @Test
    void 실제_요청에도_허용_헤더와_요청_ID_노출_헤더가_붙는다() {
        HttpResponse<String> response = new ApiClient(environment).send("GET", "/api/v1/health", null, null,
                Map.of("Origin", "http://localhost:3000"));

        assertThat(response.headers().firstValue("Access-Control-Allow-Origin")).hasValue("http://localhost:3000");
        assertThat(response.headers().firstValue("Access-Control-Expose-Headers").orElse("")).contains("X-Request-Id");
    }

    @Test
    void Swagger_서버_주소는_지금_연_주소_기준이다() {
        JsonNode docs = ApiClient.json(new ApiClient(environment).get("/api/v3/api-docs"));

        assertThat(docs.get("servers").size()).isOne();
        assertThat(docs.get("servers").get(0).get("url").asString()).isEqualTo("/");
    }
}
