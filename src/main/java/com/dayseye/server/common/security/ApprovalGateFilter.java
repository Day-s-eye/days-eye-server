package com.dayseye.server.common.security;

import com.dayseye.server.common.error.ErrorCode;
import com.dayseye.server.common.error.ErrorResponseWriter;
import com.dayseye.server.user.domain.ApprovalStatus;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * 승인 게이트 (명세 공통 규칙 4).
 * - 반려(REJECTED): 인증이 필요한 모든 API에서 403 ACCOUNT_REJECTED
 * - 승인 대기(PENDING): GET·DELETE /users/me, PUT /users/me/password만 허용, 그 외 403 NOT_APPROVED
 *   (POST /auth/logout은 공개 경로라 여기까지 오지 않는다)
 * 로그인하지 않은 요청은 그냥 통과시켜 뒤의 인가 단계가 401로 처리하게 한다.
 */
public class ApprovalGateFilter extends OncePerRequestFilter {

    private final ErrorResponseWriter errorResponseWriter;

    public ApprovalGateFilter(ErrorResponseWriter errorResponseWriter) {
        this.errorResponseWriter = errorResponseWriter;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return PublicEndpoints.matches(request);
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication != null && authentication.getPrincipal() instanceof AuthUser user) {
            ErrorCode blocked = check(user.approvalStatus(), request.getMethod(), pathOf(request));
            if (blocked != null) {
                errorResponseWriter.write(response, blocked);
                return;
            }
        }
        chain.doFilter(request, response);
    }

    /** 막아야 하면 오류 코드, 통과면 null */
    static ErrorCode check(ApprovalStatus status, String method, String path) {
        return switch (status) {
            case APPROVED -> null;
            case REJECTED -> ErrorCode.ACCOUNT_REJECTED;
            case PENDING -> allowedWhilePending(method, path) ? null : ErrorCode.NOT_APPROVED;
        };
    }

    private static boolean allowedWhilePending(String method, String path) {
        return (("GET".equals(method) || "DELETE".equals(method)) && "/api/v1/users/me".equals(path))
                || ("PUT".equals(method) && "/api/v1/users/me/password".equals(path));
    }

    private static String pathOf(HttpServletRequest request) {
        return request.getRequestURI().substring(request.getContextPath().length());
    }
}
