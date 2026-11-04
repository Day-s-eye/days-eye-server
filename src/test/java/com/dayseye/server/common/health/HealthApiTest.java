package com.dayseye.server.common.health;

import static org.assertj.core.api.Assertions.assertThat;

import com.dayseye.server.IntegrationTest;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.env.Environment;

/** GET /api/v1/health가 명세(HealthResponse)대로 응답하는지, 나머지 경로는 막혀 있는지 */
@IntegrationTest
class HealthApiTest {

    private final HttpClient http = HttpClient.newHttpClient();

    @Autowired
    Environment environment;

    @Test
    void health는_인증_없이_200과_상태를_준다() throws Exception {
        HttpResponse<String> response = get("/api/v1/health");

        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.body())
                .contains("\"status\":\"UP\"", "\"db\":\"UP\"", "\"version\":\"0.1.0\"")
                // 서울 시간, 초 단위 (예: 2026-10-28T10:00:00+09:00)
                .containsPattern("\"time\":\"\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}\\+09:00\"");
    }

    @Test
    void 인증이_필요한_경로는_막혀_있다() throws Exception {
        HttpResponse<String> response = get("/api/v1/projects");

        assertThat(response.statusCode()).isIn(401, 403);
    }

    private HttpResponse<String> get(String path) throws Exception {
        String port = environment.getRequiredProperty("local.server.port");
        HttpRequest request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path)).GET().build();
        return http.send(request, HttpResponse.BodyHandlers.ofString());
    }
}
