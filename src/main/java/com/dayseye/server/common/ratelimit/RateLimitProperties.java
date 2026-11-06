package com.dayseye.server.common.ratelimit;

import jakarta.validation.constraints.Min;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/** app.rate-limit.* — 같은 IP가 API 하나를 1분에 몇 번까지 부를 수 있는지 (서버 메모리 기준) */
@Validated
@ConfigurationProperties("app.rate-limit")
public record RateLimitProperties(@Min(1) int perIpPerMinute) {
}
