package com.dayseye.server.notification.service;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/** app.mail.* — 실패 시 바로 다시 보내는 횟수(3)와 간격(1초, 2초...). 재시도 스케줄러는 두지 않는다 */
@Validated
@ConfigurationProperties("app.mail")
public record MailProperties(@Min(1) int maxAttempts, @NotNull Duration retryBackoff) {
}
