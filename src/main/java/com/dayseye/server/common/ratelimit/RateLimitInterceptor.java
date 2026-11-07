package com.dayseye.server.common.ratelimit;

import com.dayseye.server.common.error.BusinessException;
import com.dayseye.server.common.error.ErrorCode;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;

/**
 * @RateLimited가 붙은 API를 부르기 전에 같은 IP의 요청 수를 확인한다.
 * 요청 본문을 읽기 전에 세므로 입력이 틀린 요청도 횟수에 들어간다.
 * 넘으면 BusinessException(TOO_MANY_REQUESTS) → GlobalExceptionHandler가 429로 응답한다.
 */
@Component
public class RateLimitInterceptor implements HandlerInterceptor {

    private final IpRateLimiter limiter;

    public RateLimitInterceptor(IpRateLimiter limiter) {
        this.limiter = limiter;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        if (handler instanceof HandlerMethod method) {
            RateLimited limit = method.getMethodAnnotation(RateLimited.class);
            if (limit != null && !limiter.tryAcquire(limit.value() + "|" + ClientIp.of(request))) {
                throw new BusinessException(ErrorCode.TOO_MANY_REQUESTS);
            }
        }
        return true;
    }
}
