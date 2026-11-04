package com.dayseye.server.common.logging;

import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;

/**
 * 요청 ID 필터를 가장 먼저 실행한다 (그 뒤의 CloudFront 검증·인증 로그에도 요청 ID가 붙도록).
 * 로그 형식: 로컬은 사람이 읽는 한 줄 + [요청 ID], 운영은 JSON(ECS) — application.yml / application-prod.yml
 */
@Configuration(proxyBeanMethods = false)
public class LoggingConfig {

    @Bean
    FilterRegistrationBean<RequestIdFilter> requestIdFilter() {
        FilterRegistrationBean<RequestIdFilter> registration = new FilterRegistrationBean<>(new RequestIdFilter());
        registration.setOrder(Ordered.HIGHEST_PRECEDENCE);
        return registration;
    }
}
