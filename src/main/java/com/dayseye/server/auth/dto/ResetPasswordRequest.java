package com.dayseye.server.auth.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** POST /auth/reset-password. 새 비밀번호 규칙은 입력 검증에서 먼저 확인한다 (코드 시도 횟수를 세지 않음) */
public record ResetPasswordRequest(
        @NotBlank(message = InputRules.REQUIRED)
        @Email(message = InputRules.EMAIL_REASON)
        @Size(max = 255, message = "255자 이하")
        String email,

        @NotNull(message = InputRules.REQUIRED)
        @Pattern(regexp = InputRules.CODE, message = InputRules.CODE_REASON)
        String code,

        @NotNull(message = InputRules.REQUIRED)
        @Pattern(regexp = InputRules.PASSWORD, message = InputRules.PASSWORD_REASON)
        String newPassword) {

    public ResetPasswordRequest {
        email = InputRules.normalizeEmail(email);
    }
}
