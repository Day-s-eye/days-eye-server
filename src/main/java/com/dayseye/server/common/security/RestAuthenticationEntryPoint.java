package com.dayseye.server.common.security;

import com.dayseye.server.common.error.ErrorCode;
import com.dayseye.server.common.error.ErrorResponseWriter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.stereotype.Component;

/** 로그인이 필요한데 안 된 경우 401. 토큰 문제면 TOKEN_EXPIRED·TOKEN_INVALID, 토큰이 없으면 UNAUTHORIZED */
@Component
@RequiredArgsConstructor
public class RestAuthenticationEntryPoint implements AuthenticationEntryPoint {

    private final ErrorResponseWriter errorResponseWriter;

    @Override
    public void commence(HttpServletRequest request, HttpServletResponse response, AuthenticationException e)
            throws IOException {
        Object reason = request.getAttribute(JwtAuthenticationFilter.AUTH_ERROR_ATTRIBUTE);
        ErrorCode code = reason instanceof ErrorCode errorCode ? errorCode : ErrorCode.UNAUTHORIZED;
        errorResponseWriter.write(response, code);
    }
}
