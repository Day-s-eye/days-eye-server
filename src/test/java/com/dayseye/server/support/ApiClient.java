package com.dayseye.server.support;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;
import org.springframework.core.env.Environment;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * 통합 테스트에서 실제 HTTP 요청을 보내는 도우미 (서버는 임의 포트로 떠 있다).
 * 요청마다 X-Forwarded-For에 임의 IP를 넣는다: 인증 API의 IP별 요청 제한(분당 20회)에 테스트끼리 걸리지 않게.
 * 요청 제한 자체를 확인할 때는 headers로 IP를 직접 정한다.
 */
public final class ApiClient {

    private static final JsonMapper JSON = JsonMapper.builder().build();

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

    public HttpResponse<String> post(String path, String jsonBody) {
        return send("POST", path, jsonBody, null);
    }

    public HttpResponse<String> send(String method, String path, String jsonBody, String accessToken) {
        return send(method, path, jsonBody, accessToken, Map.of());
    }

    public HttpResponse<String> send(String method, String path, String jsonBody, String accessToken,
                                     Map<String, String> headers) {
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(baseUrl + path));
        if (!headers.containsKey("X-Forwarded-For")) {
            builder.header("X-Forwarded-For", randomIp());
        }
        headers.forEach(builder::header);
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

    /** multipart/form-data로 파일 하나를 보낸다 (표지·사진 업로드) */
    public HttpResponse<String> multipart(String method, String path, String accessToken, String partName,
                                          String filename, String contentType, byte[] content) {
        return multipart(method, path, accessToken, Map.of(), partName, filename, contentType, content);
    }

    /** multipart/form-data로 글자 항목(fields)과 파일 하나를 보낸다 (사진 업로드의 seq, captureMode). partName이 null이면 파일 없이 */
    public HttpResponse<String> multipart(String method, String path, String accessToken, Map<String, String> fields,
                                          String partName, String filename, String contentType, byte[] content) {
        String boundary = "----dayseye" + System.nanoTime();
        StringBuilder text = new StringBuilder();
        fields.forEach((name, value) -> text.append("--").append(boundary).append("\r\n")
                .append("Content-Disposition: form-data; name=\"").append(name).append("\"\r\n\r\n")
                .append(value).append("\r\n"));
        if (partName == null) {
            content = new byte[0];
        } else {
            text.append("--").append(boundary).append("\r\n")
                    .append("Content-Disposition: form-data; name=\"").append(partName).append("\"; filename=\"")
                    .append(filename).append("\"\r\n")
                    .append("Content-Type: ").append(contentType).append("\r\n\r\n");
        }
        byte[] head = text.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8);
        byte[] tail = ((partName == null ? "" : "\r\n") + "--" + boundary + "--\r\n").getBytes(java.nio.charset.StandardCharsets.UTF_8);
        byte[] body = new byte[head.length + content.length + tail.length];
        System.arraycopy(head, 0, body, 0, head.length);
        System.arraycopy(content, 0, body, head.length, content.length);
        System.arraycopy(tail, 0, body, head.length + content.length, tail.length);

        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(baseUrl + path))
                .header("X-Forwarded-For", randomIp())
                .header("Content-Type", "multipart/form-data; boundary=" + boundary)
                .method(method, HttpRequest.BodyPublishers.ofByteArray(body));
        if (accessToken != null) {
            builder.header("Authorization", "Bearer " + accessToken);
        }
        try {
            return http.send(builder.build(), HttpResponse.BodyHandlers.ofString());
        } catch (Exception e) {
            throw new IllegalStateException("요청 실패: " + method + " " + path, e);
        }
    }

    public static JsonNode json(HttpResponse<String> response) {
        return JSON.readTree(response.body());
    }

    /** 문자열 안의 따옴표 등을 JSON에 맞게 바꿔 요청 본문을 만든다 */
    public static String body(Map<String, ?> fields) {
        return JSON.writeValueAsString(fields);
    }

    private static String randomIp() {
        ThreadLocalRandom random = ThreadLocalRandom.current();
        return "10." + random.nextInt(256) + "." + random.nextInt(256) + "." + random.nextInt(1, 255);
    }
}
