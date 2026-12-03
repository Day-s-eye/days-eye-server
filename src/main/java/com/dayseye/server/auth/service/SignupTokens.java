package com.dayseye.server.auth.service;

import com.dayseye.server.auth.domain.SocialProvider;
import com.dayseye.server.common.error.BusinessException;
import com.dayseye.server.common.error.ErrorCode;
import com.dayseye.server.common.security.JwtProperties;
import io.jsonwebtoken.Claims;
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
 * 소셜 가입 토큰 (socialLogin의 SIGNUP_REQUIRED → socialSignup). 서버 서명 JWT(HS256), 10분.
 * 확인을 마친 소셜 계정(제공자·sub·이메일)을 담아, 가입 완료 때 ID 토큰을 다시 받지 않아도 되게 한다.
 * typ이 달라 액세스 토큰으로는 쓸 수 없다 (JwtProvider는 typ=access만 받음).
 */
@Component
public class SignupTokens {

    private static final String TYPE_CLAIM = "typ";
    private static final String TYPE = "social-signup";

    private final SecretKey key;
    private final JwtProperties jwtProperties;
    private final SocialProperties socialProperties;
    private final Clock clock;

    public SignupTokens(JwtProperties jwtProperties, SocialProperties socialProperties, Clock clock) {
        this.key = Keys.hmacShaKeyFor(jwtProperties.secret().getBytes(StandardCharsets.UTF_8));
        this.jwtProperties = jwtProperties;
        this.socialProperties = socialProperties;
        this.clock = clock;
    }

    /** 가입 토큰에 담긴 소셜 계정 */
    public record Pending(SocialProvider provider, String subject, String email) {
    }

    public String issue(IdTokenVerifier.Identity identity) {
        Instant now = clock.instant();
        return Jwts.builder()
                .issuer(jwtProperties.issuer())
                .subject(identity.subject())
                .claim(TYPE_CLAIM, TYPE)
                .claim("provider", identity.provider().name())
                .claim("email", identity.email())
                .issuedAt(Date.from(now))
                .expiration(Date.from(now.plus(socialProperties.signupTokenTtl())))
                .signWith(key)
                .compact();
    }

    /** 만료·위조·다른 종류 토큰은 401 SIGNUP_TOKEN_INVALID */
    public Pending parse(String token) {
        try {
            Claims claims = Jwts.parser()
                    .verifyWith(key)
                    .requireIssuer(jwtProperties.issuer())
                    .require(TYPE_CLAIM, TYPE)
                    .clock(() -> Date.from(clock.instant()))
                    .build()
                    .parseSignedClaims(token)
                    .getPayload();
            return new Pending(SocialProvider.valueOf(claims.get("provider", String.class)), claims.getSubject(),
                    claims.get("email", String.class));
        } catch (JwtException | IllegalArgumentException | NullPointerException e) {
            throw new BusinessException(ErrorCode.SIGNUP_TOKEN_INVALID);
        }
    }
}
