package com.dayseye.server.common.config;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * Flyway V2(첫 관리자 계정)에 넣는 값. 운영은 .env의 ADMIN_* 환경변수.
 * SQL에 그대로 들어가므로 시작할 때 형식을 먼저 검사한다 (따옴표 금지, BCrypt 해시 형식).
 */
@Validated
@ConfigurationProperties("app.admin-seed")
public record AdminSeedProperties(
        @NotBlank
        @Pattern(regexp = "^[a-z0-9]{4,20}$", message = "영문 소문자·숫자 4~20자여야 합니다")
        String loginId,

        @NotBlank
        @Email
        @Size(max = 255)
        @Pattern(regexp = "^[^'\"\\\\\\s]+$", message = "따옴표·역슬래시·공백을 쓸 수 없습니다")
        String email,

        @NotBlank
        @Size(max = 50)
        @Pattern(regexp = "^[^'\"\\\\]+$", message = "따옴표·역슬래시를 쓸 수 없습니다")
        String name,

        @NotBlank
        @Pattern(regexp = "^\\$2[aby]\\$\\d{2}\\$[./A-Za-z0-9]{53}$",
                message = "BCrypt 해시 형식이 아닙니다. .env에서 작은따옴표로 감쌌는지($가 변수로 해석돼 깨지지 않았는지) 확인하세요")
        String passwordHash) {
}
