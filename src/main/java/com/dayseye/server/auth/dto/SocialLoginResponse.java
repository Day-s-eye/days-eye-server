package com.dayseye.server.auth.dto;

/**
 * 소셜 로그인 결과. LOGGED_IN이면 tokens만, SIGNUP_REQUIRED면 signupToken·email·name만 값이 있고 나머지는 null.
 *
 * @param result      LOGGED_IN | SIGNUP_REQUIRED
 * @param signupToken 가입 토큰 (10분). POST /auth/signup/social에 보낸다
 * @param email       제공자가 준 이메일 (가입 화면 표시용)
 * @param name        제공자가 준 이름 (없을 수 있음)
 */
public record SocialLoginResponse(String result, TokenResponse tokens, String signupToken, String email, String name) {

    public static SocialLoginResponse loggedIn(TokenResponse tokens) {
        return new SocialLoginResponse("LOGGED_IN", tokens, null, null, null);
    }

    public static SocialLoginResponse signupRequired(String signupToken, String email, String name) {
        return new SocialLoginResponse("SIGNUP_REQUIRED", null, signupToken, email, name);
    }
}
