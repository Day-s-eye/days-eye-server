package com.dayseye.server.auth.service;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * app.auth.* — 로그인 잠금과 인증 코드 규칙 (명세 login, sendEmailCode, findLoginId 설명의 숫자).
 *
 * @param maxLoginFailures  비밀번호를 이 횟수만큼 연속으로 틀리면 잠금 (5)
 * @param lockDuration      잠금 시간 (10분)
 * @param codeTtl           인증 코드 유효 시간 (10분)
 * @param codeResendInterval 같은 이메일·용도로 다시 받을 수 있는 간격 (60초)
 * @param codeDailyLimit    같은 이메일로 최근 24시간에 받을 수 있는 코드 수, 용도 합산 (10)
 * @param codeMaxAttempts   코드를 이 횟수만큼 틀리면 그 코드는 더 이상 쓸 수 없음 (5)
 */
@Validated
@ConfigurationProperties("app.auth")
public record AuthProperties(
        @Min(1) int maxLoginFailures,
        @NotNull Duration lockDuration,
        @NotNull Duration codeTtl,
        @NotNull Duration codeResendInterval,
        @Min(1) int codeDailyLimit,
        @Min(1) int codeMaxAttempts) {
}
