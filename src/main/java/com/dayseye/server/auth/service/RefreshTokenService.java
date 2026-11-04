package com.dayseye.server.auth.service;

import com.dayseye.server.auth.domain.RefreshToken;
import com.dayseye.server.auth.repository.RefreshTokenRepository;
import com.dayseye.server.common.error.BusinessException;
import com.dayseye.server.common.error.ErrorCode;
import com.dayseye.server.common.security.JwtProperties;
import com.dayseye.server.common.util.TokenHasher;
import com.dayseye.server.common.util.UtcTime;
import java.time.Clock;
import java.time.LocalDateTime;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 리프레시 토큰 저장소: 발급, 회전(재발급마다 새 토큰), 폐기.
 * 3단계의 로그인·토큰 재발급·로그아웃·비밀번호 변경이 이 서비스를 쓴다.
 */
@Service
@RequiredArgsConstructor
public class RefreshTokenService {

    private final RefreshTokenRepository repository;
    private final JwtProperties jwtProperties;
    private final Clock clock;

    /** 새 리프레시 토큰. 원문은 이 반환값에서만 얻을 수 있다 */
    @Transactional
    public IssuedRefreshToken issue(long userId) {
        String raw = TokenHasher.randomToken();
        LocalDateTime expiresAt = UtcTime.now(clock).plus(jwtProperties.refreshTokenTtl());
        repository.save(new RefreshToken(userId, TokenHasher.sha256Hex(raw), expiresAt));
        return new IssuedRefreshToken(raw, jwtProperties.refreshTokenTtl().toSeconds());
    }

    /**
     * 토큰 회전: 받은 토큰을 폐기하고 새 토큰을 발급한다.
     * 없는 토큰·만료·이미 폐기(동시 재발급에서 진 쪽 포함)는 401 REFRESH_TOKEN_INVALID.
     */
    @Transactional
    public Rotation rotate(String rawToken) {
        LocalDateTime now = UtcTime.now(clock);
        RefreshToken token = repository.findByTokenHash(TokenHasher.sha256Hex(rawToken))
                .filter(t -> t.isUsable(now))
                .orElseThrow(() -> new BusinessException(ErrorCode.REFRESH_TOKEN_INVALID));
        if (repository.revokeIfActive(token.getId(), now) != 1) {
            throw new BusinessException(ErrorCode.REFRESH_TOKEN_INVALID);
        }
        return new Rotation(token.getUserId(), issue(token.getUserId()));
    }

    /** 로그아웃: 그 토큰만 폐기. 없거나 이미 폐기된 토큰이어도 오류 없이 끝난다 (여러 번 눌러도 같은 결과) */
    @Transactional
    public void revoke(String rawToken) {
        repository.findByTokenHash(TokenHasher.sha256Hex(rawToken))
                .ifPresent(t -> repository.revokeIfActive(t.getId(), UtcTime.now(clock)));
    }

    /** 그 사용자의 모든 기기 로그아웃 (비밀번호 변경·재설정, 가입 반려) */
    @Transactional
    public int revokeAll(long userId) {
        return repository.revokeAllActive(userId, UtcTime.now(clock));
    }

    /** 발급 결과: 원문 토큰과 유효 시간(초, 1209600 = 14일) */
    public record IssuedRefreshToken(String token, long expiresInSeconds) {
    }

    /** 회전 결과: 토큰 주인과 새로 발급한 토큰 */
    public record Rotation(long userId, IssuedRefreshToken newToken) {
    }
}
