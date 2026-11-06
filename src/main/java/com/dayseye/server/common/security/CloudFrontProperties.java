package com.dayseye.server.common.security;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * app.cloudfront.* — CloudFront가 원본(EC2)으로 보낼 때 붙이는 사용자 지정 헤더의 이름과 값.
 * 운영(prod)에서만 검사한다. 값은 .env의 CLOUDFRONT_ORIGIN_SECRET.
 */
@ConfigurationProperties("app.cloudfront")
public record CloudFrontProperties(String originHeader, String originSecret) {
}
