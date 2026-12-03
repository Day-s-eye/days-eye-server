package com.dayseye.server.auth.dto;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** POST /auth/signup/social: 소셜 로그인에서 받은 가입 토큰 + 이름 확인 + 약관 동의 */
public record SocialSignupRequest(
        @NotBlank(message = InputRules.REQUIRED)
        String signupToken,

        @NotBlank(message = InputRules.REQUIRED)
        @Size(max = 50, message = "1~50자")
        String name,

        @NotNull(message = InputRules.REQUIRED)
        @AssertTrue(message = "서비스 이용약관에 동의해야 합니다")
        Boolean agreeTerms,

        @NotNull(message = InputRules.REQUIRED)
        @AssertTrue(message = "개인정보 수집·이용에 동의해야 합니다")
        Boolean agreePrivacy) {
}
