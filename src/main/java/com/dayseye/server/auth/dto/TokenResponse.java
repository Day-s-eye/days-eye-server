package com.dayseye.server.auth.dto;

import com.dayseye.server.user.dto.MeResponse;

/**
 * 로그인·토큰 재발급 응답. 리프레시 토큰 원문은 이 응답에서만 전달한다 (DB에는 해시만).
 *
 * @param accessTokenExpiresIn  초 단위 (1800 = 30분)
 * @param refreshTokenExpiresIn 초 단위 (1209600 = 14일)
 */
public record TokenResponse(
        String accessToken,
        long accessTokenExpiresIn,
        String refreshToken,
        long refreshTokenExpiresIn,
        MeResponse user) {
}
