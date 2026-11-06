package com.dayseye.server.common.logging;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.UUID;
import java.util.regex.Pattern;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.MDC;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * 요청마다 요청 ID를 붙이고 한 줄 요청 로그를 남긴다 (CLAUDE.md 규칙 13).
 * - 요청 헤더 X-Request-Id가 올바른 형식이면 그대로 쓰고, 없거나 이상하면 새로 만든다
 * - 로그(MDC "requestId")와 응답 헤더 X-Request-Id에 같은 값 → 앱·웹 오류 신고 때 로그를 바로 찾을 수 있다
 * - 요청 로그에는 메서드·경로·상태·시간만 남긴다 (쿼리 문자열·헤더·본문은 남기지 않아 비밀번호·토큰이 섞이지 않음)
 * - /api/v1/health는 cron이 1분마다 부르므로 요청 로그를 남기지 않는다
 */
@Slf4j
public class RequestIdFilter extends OncePerRequestFilter {

    public static final String HEADER = "X-Request-Id";
    public static final String MDC_KEY = "requestId";

    private static final Pattern VALID = Pattern.compile("^[A-Za-z0-9-]{8,64}$");
    private static final String HEALTH_PATH = "/api/v1/health";

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String incoming = request.getHeader(HEADER);
        String requestId = incoming != null && VALID.matcher(incoming).matches() ? incoming : UUID.randomUUID().toString();
        MDC.put(MDC_KEY, requestId);
        response.setHeader(HEADER, requestId);
        long started = System.nanoTime();
        try {
            chain.doFilter(request, response);
        } finally {
            String path = request.getRequestURI();
            if (!HEALTH_PATH.equals(path)) {
                log.info("{} {} → {} ({}ms)", request.getMethod(), path, response.getStatus(),
                        (System.nanoTime() - started) / 1_000_000);
            }
            MDC.remove(MDC_KEY);
        }
    }
}
