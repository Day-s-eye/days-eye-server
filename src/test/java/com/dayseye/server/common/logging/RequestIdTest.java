package com.dayseye.server.common.logging;

import static org.assertj.core.api.Assertions.assertThat;

import com.dayseye.server.IntegrationTest;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.env.Environment;

/** 모든 응답에 X-Request-Id가 붙는지 (로그의 requestId와 같은 값) */
@IntegrationTest
class RequestIdTest {

    @Autowired
    Environment environment;

    @Test
    void 요청_ID가_없으면_새로_만들어_응답_헤더에_넣는다() throws Exception {
        String id = call(null).headers().firstValue("X-Request-Id").orElseThrow();

        assertThat(id).matches("[0-9a-f-]{36}");
    }

    @Test
    void 올바른_요청_ID를_보내면_그대로_쓴다() throws Exception {
        assertThat(call("app-req-12345678").headers().firstValue("X-Request-Id")).hasValue("app-req-12345678");
    }

    @Test
    void 형식이_이상한_요청_ID는_새로_만든다() throws Exception {
        assertThat(call("bad id with spaces").headers().firstValue("X-Request-Id"))
                .hasValueSatisfying(id -> assertThat(id).matches("[0-9a-f-]{36}"));
    }

    private HttpResponse<String> call(String requestId) throws Exception {
        String port = environment.getRequiredProperty("local.server.port");
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/v1/health"));
        if (requestId != null) {
            builder.header("X-Request-Id", requestId);
        }
        return HttpClient.newHttpClient().send(builder.build(), HttpResponse.BodyHandlers.ofString());
    }
}
