package com.dayseye.server.catalog.service;

import com.dayseye.server.common.error.BusinessException;
import com.dayseye.server.common.error.ErrorCode;
import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.stream.Collectors;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * 국립중앙도서관 Open API 호출 (ISBN 서지정보, 자료검색). 응답은 JSON 그대로 돌려주고 해석은 CatalogService가 한다.
 * - 키·요청 주소(키가 들어 있음)·외부 응답 전문은 로그에 남기지 않는다
 * - 시간 초과는 504 CATALOG_API_TIMEOUT, 그 밖의 실패(연결, HTTP 오류, 외부 오류 코드, 해석 불가)는 502 CATALOG_API_ERROR
 */
@Slf4j
@Component
@EnableConfigurationProperties(CatalogProperties.class)
public class NationalLibraryClient {

    private static final String USER_AGENT = "DaysEye/1.0 (+https://github.com/Day-s-eye)";

    private final CatalogProperties properties;
    private final JsonMapper jsonMapper;
    private final HttpClient http;

    public NationalLibraryClient(CatalogProperties properties, JsonMapper jsonMapper) {
        this.properties = properties;
        this.jsonMapper = jsonMapper;
        this.http = HttpClient.newBuilder()
                .connectTimeout(properties.connectTimeout())
                .followRedirects(HttpClient.Redirect.NORMAL)
                .build();
    }

    /** ISBN 서지정보 (cert_key, result_style=json을 붙인다) */
    public JsonNode seoji(Map<String, String> params) {
        Map<String, String> query = new LinkedHashMap<>();
        query.put("cert_key", key());
        query.put("result_style", "json");
        query.putAll(params);
        return get("seoji", properties.seojiUrl(), query);
    }

    /** 자료검색 (key, apiType=json을 붙인다) */
    public JsonNode search(Map<String, String> params) {
        Map<String, String> query = new LinkedHashMap<>();
        query.put("key", key());
        query.put("apiType", "json");
        query.putAll(params);
        return get("search", properties.searchUrl(), query);
    }

    private String key() {
        if (!properties.configured()) {
            throw new BusinessException(ErrorCode.CATALOG_NOT_CONFIGURED);
        }
        return properties.nlKey();
    }

    private JsonNode get(String api, URI base, Map<String, String> query) {
        URI uri = URI.create(base + "?" + query.entrySet().stream()
                .map(e -> e.getKey() + "=" + URLEncoder.encode(e.getValue(), StandardCharsets.UTF_8))
                .collect(Collectors.joining("&")));
        HttpRequest request = HttpRequest.newBuilder(uri)
                .timeout(properties.readTimeout())
                .header("User-Agent", USER_AGENT)
                .header("Accept", "application/json")
                .GET()
                .build();
        HttpResponse<String> response;
        try {
            response = http.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        } catch (HttpTimeoutException e) {
            log.warn("국립중앙도서관 API 시간 초과 api={}", api);
            throw new BusinessException(ErrorCode.CATALOG_API_TIMEOUT);
        } catch (IOException e) {
            log.warn("국립중앙도서관 API 연결 실패 api={} error={}", api, e.getClass().getSimpleName());
            throw new BusinessException(ErrorCode.CATALOG_API_ERROR);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new BusinessException(ErrorCode.CATALOG_API_ERROR);
        }
        if (response.statusCode() != 200) {
            log.warn("국립중앙도서관 API HTTP 오류 api={} status={}", api, response.statusCode());
            throw new BusinessException(ErrorCode.CATALOG_API_ERROR);
        }
        JsonNode body;
        try {
            body = jsonMapper.readTree(response.body());
        } catch (JacksonException e) {
            log.warn("국립중앙도서관 API 응답을 읽지 못했습니다 api={}", api);
            throw new BusinessException(ErrorCode.CATALOG_API_ERROR);
        }
        String errorCode = errorCode(body);
        if (errorCode != null) {
            // 010·011은 키 문제 (미등록·유효하지 않음). 운영자가 .env의 NL_API_KEY를 확인해야 한다
            log.warn("국립중앙도서관 API 오류 api={} code={}{}", api, errorCode,
                    "010".equals(errorCode) || "011".equals(errorCode) ? " (인증키 확인 필요)" : "");
            throw new BusinessException(ErrorCode.CATALOG_API_ERROR);
        }
        return body;
    }

    /** 서지정보는 {"RESULT":"ERROR","ERR_CODE":..}, 자료검색은 {"errorCode":..} 형식으로 오류를 준다 */
    private static String errorCode(JsonNode body) {
        if (!body.isObject()) {
            return "형식";
        }
        if (body.has("ERR_CODE")) {
            return body.get("ERR_CODE").asString();
        }
        if (body.has("errorCode")) {
            return body.get("errorCode").asString();
        }
        return null;
    }
}
