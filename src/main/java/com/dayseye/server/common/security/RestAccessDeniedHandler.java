package com.dayseye.server.common.security;

import com.dayseye.server.common.error.ErrorCode;
import com.dayseye.server.common.error.ErrorResponseWriter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.stereotype.Component;

/** 로그인은 했지만 역할이 맞지 않을 때 403 FORBIDDEN (예: 관리자 전용 API를 제작 담당자가 호출) */
@Component
@RequiredArgsConstructor
public class RestAccessDeniedHandler implements AccessDeniedHandler {

    private final ErrorResponseWriter errorResponseWriter;

    @Override
    public void handle(HttpServletRequest request, HttpServletResponse response, AccessDeniedException e)
            throws IOException {
        errorResponseWriter.write(response, ErrorCode.FORBIDDEN);
    }
}
