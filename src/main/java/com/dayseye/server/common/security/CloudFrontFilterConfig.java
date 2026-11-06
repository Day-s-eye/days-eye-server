package com.dayseye.server.common.security;

import com.dayseye.server.common.error.ErrorResponseWriter;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.core.Ordered;

/** 운영(prod) 프로필에서만 CloudFront 헤더 검증 필터를 켠다. 요청 ID 필터 다음, 보안 필터보다 먼저 */
@Configuration(proxyBeanMethods = false)
@Profile("prod")
public class CloudFrontFilterConfig {

    @Bean
    FilterRegistrationBean<CloudFrontOriginFilter> cloudFrontOriginFilter(CloudFrontProperties properties,
                                                                           ErrorResponseWriter errorResponseWriter) {
        FilterRegistrationBean<CloudFrontOriginFilter> registration = new FilterRegistrationBean<>(
                new CloudFrontOriginFilter(properties.originHeader(), properties.originSecret(), errorResponseWriter));
        registration.setOrder(Ordered.HIGHEST_PRECEDENCE + 1);
        return registration;
    }
}
