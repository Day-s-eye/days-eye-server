package com.dayseye.server.auth.service;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;

/** app.auth.* 설정을 읽는다 (로그인 잠금, 인증 코드 규칙) */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(AuthProperties.class)
class AuthConfig {
}
