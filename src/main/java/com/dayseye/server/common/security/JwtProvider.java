package com.dayseye.server.common.security;

import com.dayseye.server.common.error.ErrorCode;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.ExpiredJwtException;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.util.Date;
import javax.crypto.SecretKey;
import org.springframework.stereotype.Component;

/**
 * 액세스 토큰(JWT, HS256) 발급·검증. 토큰에는 사용자 id만 담는다.
 * 승인 상태·역할은 토큰에 넣지 않고 요청마다 DB에서 읽는다 (관리자가 승인·반려하면 바로 반영되도록).
 */
@Component
public class JwtProvider {

    private static final String TOKEN_TYPE_CLAIM = "typ";
    private static final String ACCESS_TOKEN_TYPE = "access";

    private final SecretKey key;
    private final JwtProperties properties;
    private final Clock clock;

    public JwtProvider(JwtProperties properties, Clock clock) {
        this.key = Keys.hmacShaKeyFor(properties.secret().getBytes(StandardCharsets.UTF_8));
        this.properties = properties;
        this.clock = clock;
    }

    public String issueAccessToken(long userId) {
        Instant now = clock.instant();
        return Jwts.builder()
                .issuer(properties.issuer())
                .subject(Long.toString(userId))
                .claim(TOKEN_TYPE_CLAIM, ACCESS_TOKEN_TYPE)
                .issuedAt(Date.from(now))
                .expiration(Date.from(now.plus(properties.accessTokenTtl())))
                .signWith(key)
                .compact();
    }

    /** 액세스 토큰 유효 시간(초). 로그인 응답의 accessTokenExpiresIn (1800) */
    public long accessTokenTtlSeconds() {
        return properties.accessTokenTtl().toSeconds();
    }

    /**
     * 서명·만료·발급자·종류를 확인하고 사용자 id를 돌려준다.
     * 만료면 TOKEN_EXPIRED, 그 밖의 모든 문제(위조, 형식 오류, 다른 종류 토큰)는 TOKEN_INVALID.
     */
    public long parseAccessToken(String token) {
        try {
            Claims claims = Jwts.parser()
                    .verifyWith(key)
                    .requireIssuer(properties.issuer())
                    .require(TOKEN_TYPE_CLAIM, ACCESS_TOKEN_TYPE)
                    .clock(() -> Date.from(clock.instant()))
                    .build()
                    .parseSignedClaims(token)
                    .getPayload();
            return Long.parseLong(claims.getSubject());
        } catch (ExpiredJwtException e) {
            throw new InvalidTokenException(ErrorCode.TOKEN_EXPIRED);
        } catch (JwtException | IllegalArgumentException e) {
            throw new InvalidTokenException(ErrorCode.TOKEN_INVALID);
        }
    }

    /** 액세스 토큰이 만료·위조됐을 때. 인증 필터가 받아 401 응답의 code로 쓴다 */
    public static class InvalidTokenException extends RuntimeException {

        private final ErrorCode errorCode;

        InvalidTokenException(ErrorCode errorCode) {
            super(errorCode.name());
            this.errorCode = errorCode;
        }

        public ErrorCode errorCode() {
            return errorCode;
        }
    }
}
