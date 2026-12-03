package com.dayseye.server.auth.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * POST /auth/social/{provider}.
 *
 * @param idToken 구글·애플이 앱·웹에 준 ID 토큰
 * @param name    애플 첫 로그인 때 앱·웹이 받은 이름 (선택. 애플은 이름을 토큰에 넣지 않고 첫 인증 때만 준다)
 */
public record SocialLoginRequest(
        @NotBlank(message = InputRules.REQUIRED)
        String idToken,

        @Size(max = 50, message = "50자 이하")
        String name) {
}
