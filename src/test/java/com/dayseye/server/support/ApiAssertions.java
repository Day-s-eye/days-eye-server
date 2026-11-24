package com.dayseye.server.support;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.function.BooleanSupplier;
import tools.jackson.databind.JsonNode;

/** 오류 응답 확인과 비동기 결과(메일 발송) 기다리기 */
public final class ApiAssertions {

    private ApiAssertions() {
    }

    /** 상태 코드와 ErrorResponse.code를 확인하고 본문을 돌려준다 */
    public static JsonNode assertError(HttpResponse<String> response, int status, String code) {
        assertThat(response.statusCode()).as(response.body()).isEqualTo(status);
        JsonNode body = ApiClient.json(response);
        assertThat(body.get("code").asString()).isEqualTo(code);
        assertThat(body.get("message").asString()).isNotBlank();
        assertThat(body.get("fields").isArray()).isTrue();
        return body;
    }

    /** 400 등에서 fields에 그 항목이 들어 있는지까지 확인한다 */
    public static JsonNode assertFieldError(HttpResponse<String> response, String code, String field) {
        JsonNode body = assertError(response, 400, code);
        assertThat(body.get("fields").valueStream().map(f -> f.get("field").asString()).toList()).as(response.body()).contains(field);
        return body;
    }

    /** 조건이 맞을 때까지 최대 10초 기다린다 (메일은 커밋 뒤 다른 스레드에서 나간다) */
    public static void eventually(BooleanSupplier condition) {
        long deadline = System.nanoTime() + Duration.ofSeconds(10).toNanos();
        while (System.nanoTime() < deadline) {
            try {
                if (condition.getAsBoolean()) {
                    return;
                }
            } catch (RuntimeException ignored) {
                // 아직 결과가 없을 수 있다
            }
            try {
                Thread.sleep(50);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            }
        }
        throw new AssertionError("10초 안에 조건을 만족하지 않았습니다");
    }
}
