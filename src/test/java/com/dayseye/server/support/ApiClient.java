package com.dayseye.server.support;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import org.springframework.core.env.Environment;

/** 통합 테스트에서 실제 HTTP 요청을 보내는 도우미 (서버는 임의 포트로 떠 있다) */
public final class ApiClient {

    private final HttpClient http = HttpClient.newHttpClient();
    private final String baseUrl;

    public ApiClient(Environment environment) {
        this.baseUrl = "http://localhost:" + environment.getRequiredProperty("local.server.port");
    }

    public HttpResponse<String> get(String path) {
        return send("GET", path, null, null);
    }

    public HttpResponse<String> get(String path, String accessToken) {
        return send("GET", path, null, accessToken);
    }

    public HttpResponse<String> send(String method, String path, String jsonBody, String accessToken) {
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(baseUrl + path));
        if (accessToken != null) {
            builder.header("Authorization", "Bearer " + accessToken);
        }
        if (jsonBody != null) {
            builder.header("Content-Type", "application/json");
            builder.method(method, HttpRequest.BodyPublishers.ofString(jsonBody));
        } else {
            builder.method(method, HttpRequest.BodyPublishers.noBody());
        }
        try {
            return http.send(builder.build(), HttpResponse.BodyHandlers.ofString());
        } catch (Exception e) {
            throw new IllegalStateException("요청 실패: " + method + " " + path, e);
        }
    }
}
