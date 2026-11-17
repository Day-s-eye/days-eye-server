package com.dayseye.server.common.security;

import com.dayseye.server.common.error.ErrorCode;
import com.dayseye.server.common.error.ErrorResponseWriter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * 운영 전용: CloudFront를 거치지 않고 EC2로 바로 들어온 요청을 막는다.
 * CloudFront가 붙이는 헤더 값이 .env의 값과 다르면 403 FORBIDDEN.
 * /api/v1/health는 서버 안 cron이 직접 부르므로 검사하지 않는다.
 */
public class CloudFrontOriginFilter extends OncePerRequestFilter {

    private static final String HEALTH_PATH = "/api/v1/health";

    private final String headerName;
    private final byte[] expected;
    private final ErrorResponseWriter errorResponseWriter;

    public CloudFrontOriginFilter(String headerName, String secret, ErrorResponseWriter errorResponseWriter) {
        if (headerName == null || headerName.isBlank() || secret == null || secret.length() < 16) {
            throw new IllegalStateException("CloudFront 헤더 이름과 16자 이상의 값(CLOUDFRONT_ORIGIN_SECRET)이 필요합니다");
        }
        this.headerName = headerName;
        this.expected = secret.getBytes(StandardCharsets.UTF_8);
        this.errorResponseWriter = errorResponseWriter;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return HEALTH_PATH.equals(request.getRequestURI().substring(request.getContextPath().length()));
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String actual = request.getHeader(headerName);
        // 길이·내용을 한 번에 비교 (응답 시간으로 값을 추측하지 못하게)
        if (actual == null || !MessageDigest.isEqual(actual.getBytes(StandardCharsets.UTF_8), expected)) {
            errorResponseWriter.write(response, ErrorCode.FORBIDDEN);
            return;
        }
        chain.doFilter(request, response);
    }
}
