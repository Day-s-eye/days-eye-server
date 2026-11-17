package com.dayseye.server.common.security;

import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import org.springframework.http.server.PathContainer;
import org.springframework.web.util.pattern.PathPattern;
import org.springframework.web.util.pattern.PathPatternParser;

/**
 * 인증이 필요 없는 경로 (openapi.yaml에서 security: []인 API + 문서·오류 경로).
 * 이 경로에서는 Authorization 헤더가 만료·위조여도 무시한다 (토큰 재발급·로그아웃이 만료 토큰 때문에 막히지 않도록).
 */
public final class PublicEndpoints {

    public static final String[] PATTERNS = {
            "/api/v1/health",
            "/api/v1/auth/**",
            "/api/swagger-ui.html", "/api/swagger-ui/**", "/api/v3/api-docs/**",
            "/error"
    };

    private static final List<PathPattern> PARSED = java.util.Arrays.stream(PATTERNS)
            .map(PathPatternParser.defaultInstance::parse)
            .toList();

    private PublicEndpoints() {
    }

    public static boolean matches(HttpServletRequest request) {
        PathContainer path = PathContainer.parsePath(request.getRequestURI().substring(request.getContextPath().length()));
        return PARSED.stream().anyMatch(pattern -> pattern.matches(path));
    }
}
