package com.dayseye.server.catalog.service;

import java.net.URI;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 국립중앙도서관 Open API 설정 (app.catalog).
 *
 * @param nlKey          인증키 (운영은 .env의 NL_API_KEY). 비어 있으면 도서 검색 API만 503 CATALOG_NOT_CONFIGURED
 *                       (키가 늦게 와도 서버는 뜨게 하는 예외. 다른 운영 값은 없으면 시작 실패)
 * @param seojiUrl       ISBN 서지정보 API 주소
 * @param searchUrl      자료검색 API 주소 (점자·대체자료 확인)
 * @param connectTimeout 연결 제한 시간
 * @param readTimeout    응답 제한 시간 (넘으면 504 CATALOG_API_TIMEOUT)
 * @param cacheTtl       ISBN 상세를 서버 메모리에 기억하는 시간
 */
@ConfigurationProperties("app.catalog")
public record CatalogProperties(String nlKey, URI seojiUrl, URI searchUrl, Duration connectTimeout, Duration readTimeout,
                                Duration cacheTtl) {

    public boolean configured() {
        return nlKey != null && !nlKey.isBlank();
    }
}
