package com.dayseye.server.auth.dto;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** POST /auth/signup. 이메일은 받자마자 공백 제거·소문자로 바꾼 뒤 검증한다 */
public record SignupRequest(
        @NotNull(message = InputRules.REQUIRED)
        @Pattern(regexp = InputRules.LOGIN_ID, message = InputRules.LOGIN_ID_REASON)
        String loginId,

        @NotNull(message = InputRules.REQUIRED)
        @Pattern(regexp = InputRules.PASSWORD, message = InputRules.PASSWORD_REASON)
        String password,

        @NotBlank(message = InputRules.REQUIRED)
        @Size(max = 50, message = "1~50자")
        String name,

        @NotBlank(message = InputRules.REQUIRED)
        @Email(message = InputRules.EMAIL_REASON)
        @Size(max = 255, message = "255자 이하")
        String email,

        @NotNull(message = InputRules.REQUIRED)
        @AssertTrue(message = "서비스 이용약관에 동의해야 합니다")
        Boolean agreeTerms,

        @NotNull(message = InputRules.REQUIRED)
        @AssertTrue(message = "개인정보 수집·이용에 동의해야 합니다")
        Boolean agreePrivacy) {

    public SignupRequest {
        email = InputRules.normalizeEmail(email);
    }
}
