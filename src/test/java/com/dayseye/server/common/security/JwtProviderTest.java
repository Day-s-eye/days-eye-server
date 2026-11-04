package com.dayseye.server.common.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.dayseye.server.common.error.ErrorCode;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;

/** 액세스 토큰: 30분 만료, 위조·다른 키·다른 발급자 거부 */
class JwtProviderTest {

    private static final JwtProperties PROPERTIES = new JwtProperties(
            "test-only-jwt-secret-at-least-32-bytes!!", "days-eye", Duration.ofMinutes(30), Duration.ofDays(14));
    private static final Instant ISSUED_AT = Instant.parse("2026-11-05T00:00:00Z");

    private final JwtProvider issuer = providerAt(ISSUED_AT);

    @Test
    void 발급한_토큰에서_사용자_id를_읽는다() {
        String token = issuer.issueAccessToken(42L);

        assertThat(providerAt(ISSUED_AT.plusSeconds(60)).parseAccessToken(token)).isEqualTo(42L);
        assertThat(issuer.accessTokenTtlSeconds()).isEqualTo(1800);
    }

    @Test
    void 삼십분이_지나면_TOKEN_EXPIRED() {
        String token = issuer.issueAccessToken(42L);

        assertThat(providerAt(ISSUED_AT.plus(Duration.ofMinutes(29))).parseAccessToken(token)).isEqualTo(42L);
        assertThatThrownBy(() -> providerAt(ISSUED_AT.plus(Duration.ofMinutes(31))).parseAccessToken(token))
                .isInstanceOf(JwtProvider.InvalidTokenException.class)
                .extracting(e -> ((JwtProvider.InvalidTokenException) e).errorCode())
                .isEqualTo(ErrorCode.TOKEN_EXPIRED);
    }

    @Test
    void 내용을_바꾼_토큰은_TOKEN_INVALID() {
        String token = issuer.issueAccessToken(42L);
        String[] parts = token.split("\\.");
        String forgedPayload = java.util.Base64.getUrlEncoder().withoutPadding()
                .encodeToString("{\"iss\":\"days-eye\",\"sub\":\"1\",\"typ\":\"access\",\"exp\":9999999999}".getBytes());

        assertInvalid(issuer, parts[0] + "." + forgedPayload + "." + parts[2]);
    }

    @Test
    void 다른_키로_서명한_토큰은_TOKEN_INVALID() {
        JwtProvider other = new JwtProvider(new JwtProperties(
                "another-secret-that-is-also-32-bytes-long", "days-eye", Duration.ofMinutes(30), Duration.ofDays(14)),
                Clock.fixed(ISSUED_AT, ZoneOffset.UTC));

        assertInvalid(issuer, other.issueAccessToken(42L));
    }

    @Test
    void 발급자가_다르거나_형식이_틀리면_TOKEN_INVALID() {
        JwtProvider otherIssuer = new JwtProvider(new JwtProperties(
                PROPERTIES.secret(), "someone-else", Duration.ofMinutes(30), Duration.ofDays(14)),
                Clock.fixed(ISSUED_AT, ZoneOffset.UTC));

        assertInvalid(issuer, otherIssuer.issueAccessToken(42L));
        assertInvalid(issuer, "not-a-jwt");
        assertInvalid(issuer, "");
    }

    private static JwtProvider providerAt(Instant now) {
        return new JwtProvider(PROPERTIES, Clock.fixed(now, ZoneOffset.UTC));
    }

    private static void assertInvalid(JwtProvider provider, String token) {
        assertThatThrownBy(() -> provider.parseAccessToken(token))
                .isInstanceOf(JwtProvider.InvalidTokenException.class)
                .extracting(e -> ((JwtProvider.InvalidTokenException) e).errorCode())
                .isEqualTo(ErrorCode.TOKEN_INVALID);
    }
}
