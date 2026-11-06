package com.dayseye.server.auth.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * POST /auth/login. 비밀번호는 가입 규칙으로 검사하지 않는다 (규칙 밖 입력은 "불일치"로 처리해 규칙을 알려 주지 않음).
 */
public record LoginRequest(
        @NotBlank(message = InputRules.REQUIRED)
        @Size(max = 50, message = "50자 이하")
        String loginId,

        @NotBlank(message = InputRules.REQUIRED)
        @Size(max = 64, message = "64자 이하")
        String password) {
}
