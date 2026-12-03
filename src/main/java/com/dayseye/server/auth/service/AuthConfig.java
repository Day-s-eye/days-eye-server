package com.dayseye.server.auth.service;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;

/** app.auth.*(로그인 잠금, 인증 코드 규칙)와 app.social.*(구글·애플 로그인) 설정을 읽는다 */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties({AuthProperties.class, SocialProperties.class})
class AuthConfig {
}
