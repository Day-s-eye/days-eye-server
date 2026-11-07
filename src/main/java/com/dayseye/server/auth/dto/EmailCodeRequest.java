package com.dayseye.server.auth.dto;

import com.dayseye.server.auth.domain.CodePurpose;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** POST /auth/email-codes */
public record EmailCodeRequest(
        @NotBlank(message = InputRules.REQUIRED)
        @Email(message = InputRules.EMAIL_REASON)
        @Size(max = 255, message = "255자 이하")
        String email,

        @NotNull(message = InputRules.REQUIRED)
        CodePurpose purpose) {

    public EmailCodeRequest {
        email = InputRules.normalizeEmail(email);
    }
}
