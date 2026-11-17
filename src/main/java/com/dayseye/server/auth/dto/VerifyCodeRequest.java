package com.dayseye.server.auth.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** POST /auth/find-id */
public record VerifyCodeRequest(
        @NotBlank(message = InputRules.REQUIRED)
        @Email(message = InputRules.EMAIL_REASON)
        @Size(max = 255, message = "255자 이하")
        String email,

        @NotNull(message = InputRules.REQUIRED)
        @Pattern(regexp = InputRules.CODE, message = InputRules.CODE_REASON)
        String code) {

    public VerifyCodeRequest {
        email = InputRules.normalizeEmail(email);
    }
}
