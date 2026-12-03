package com.dayseye.server.auth.service;

import com.dayseye.server.auth.domain.SocialProvider;
import com.dayseye.server.auth.dto.InputRules;
import com.dayseye.server.common.error.BusinessException;
import com.dayseye.server.common.error.ErrorCode;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.LocatorAdapter;
import io.jsonwebtoken.ProtectedHeader;
import io.jsonwebtoken.security.Jwk;
import io.jsonwebtoken.security.JwkSet;
import io.jsonwebtoken.security.Jwks;
import java.io.IOException;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.Key;
import java.security.interfaces.RSAPublicKey;
import java.time.Clock;
import java.time.Instant;
import java.util.Base64;
import java.util.Date;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * 구글·애플이 앱·웹에 준 ID 토큰 확인 (서명 RS256, 발급자, 대상 aud, 만료).
 * 공개키 목록(JWKS)은 서버 메모리에 두고, 모르는 키 id가 오면 다시 받는다 (최소 간격 app.social.keys-min-refresh).
 * 토큰이 틀리면 401 SOCIAL_TOKEN_INVALID, 공개키 목록을 받지 못하면 500 (토큰 문제가 아니므로). 토큰 원문은 로그에 남기지 않는다.
 */
@Slf4j
@Component
public class IdTokenVerifier {

    private static final String RS256 = "RS256";

    private final SocialProperties properties;
    private final JsonMapper jsonMapper;
    private final Clock clock;
    private final HttpClient http;
    private final Map<SocialProvider, KeyCache> caches = new EnumMap<>(SocialProvider.class);

    public IdTokenVerifier(SocialProperties properties, JsonMapper jsonMapper, Clock clock) {
        this.properties = properties;
        this.jsonMapper = jsonMapper;
        this.clock = clock;
        this.http = HttpClient.newBuilder().connectTimeout(properties.keysTimeout()).build();
        caches.put(SocialProvider.GOOGLE, new KeyCache(SocialProvider.GOOGLE));
        caches.put(SocialProvider.APPLE, new KeyCache(SocialProvider.APPLE));
    }

    /** 확인된 사용자 정보. email은 공백 제거·소문자, 없으면 null. name은 구글만 줌 */
    public record Identity(SocialProvider provider, String subject, String email, boolean emailVerified, String name) {
    }

    /** 정해진 제공자의 토큰으로 확인 (소셜 로그인 /auth/social/{provider}) */
    public Identity verify(SocialProvider provider, String idToken) {
        SocialProperties.Provider rule = rule(provider);
        Claims claims;
        try {
            claims = Jwts.parser()
                    .keyLocator(caches.get(provider))
                    .clock(() -> Date.from(clock.instant()))
                    .clockSkewSeconds(properties.clockSkew().toSeconds())
                    .build()
                    .parseSignedClaims(idToken)
                    .getPayload();
        } catch (KeysUnavailableException e) {
            throw e;
        } catch (JwtException | IllegalArgumentException | ClassCastException e) {
            throw new BusinessException(ErrorCode.SOCIAL_TOKEN_INVALID);
        }
        Set<String> audience = claims.getAudience();
        if (claims.getIssuer() == null || !rule.issuers().contains(claims.getIssuer())
                || audience == null || audience.stream().noneMatch(rule.clientIds()::contains)
                || claims.getSubject() == null || claims.getSubject().isBlank()) {
            throw new BusinessException(ErrorCode.SOCIAL_TOKEN_INVALID);
        }
        String email = claims.get("email") instanceof String value ? InputRules.normalizeEmail(value) : null;
        String name = claims.get("name") instanceof String value && !value.isBlank() ? value.strip() : null;
        return new Identity(provider, claims.getSubject(), email, isTrue(claims.get("email_verified")), name);
    }

    /** 제공자를 토큰의 발급자(iss)로 정해서 확인 (회원 탈퇴의 본인 확인: 앱·웹은 연결된 아무 제공자의 토큰을 보냄) */
    public Identity verifyAny(String idToken) {
        String issuer = unverifiedIssuer(idToken);
        for (SocialProvider provider : SocialProvider.values()) {
            if (rule(provider).issuers().contains(issuer)) {
                return verify(provider, idToken);
            }
        }
        throw new BusinessException(ErrorCode.SOCIAL_TOKEN_INVALID);
    }

    private SocialProperties.Provider rule(SocialProvider provider) {
        return provider == SocialProvider.GOOGLE ? properties.google() : properties.apple().asProvider();
    }

    /** 애플은 email_verified를 문자열 "true"로 줄 때가 있다 */
    private static boolean isTrue(Object value) {
        return Boolean.TRUE.equals(value) || "true".equals(value);
    }

    /** 제공자를 고르려고 서명 확인 전에 iss만 읽는다. 실제 확인은 verify가 한다 */
    private String unverifiedIssuer(String idToken) {
        String[] parts = idToken == null ? new String[0] : idToken.split("\\.");
        if (parts.length != 3) {
            throw new BusinessException(ErrorCode.SOCIAL_TOKEN_INVALID);
        }
        try {
            JsonNode payload = jsonMapper.readTree(new String(Base64.getUrlDecoder().decode(parts[1]), StandardCharsets.UTF_8));
            return payload.path("iss").asString("");
        } catch (IllegalArgumentException | JacksonException e) {
            throw new BusinessException(ErrorCode.SOCIAL_TOKEN_INVALID);
        }
    }

    /** 공개키 목록을 받지 못함 (구글·애플 서버 장애, 네트워크). 토큰 문제가 아니라 500 */
    public static class KeysUnavailableException extends RuntimeException {
        KeysUnavailableException(String message, Throwable cause) {
            super(message, cause);
        }
    }

    /** 제공자 하나의 공개키 목록. 토큰 머리의 kid로 키를 찾고, RS256이 아니면 거부한다 */
    private final class KeyCache extends LocatorAdapter<Key> {

        private final SocialProvider provider;
        private Map<String, Key> keys = Map.of();
        private Instant fetchedAt = Instant.EPOCH;

        KeyCache(SocialProvider provider) {
            this.provider = provider;
        }

        @Override
        protected Key locate(ProtectedHeader header) {
            if (!RS256.equals(header.getAlgorithm()) || header.getKeyId() == null) {
                throw new BusinessException(ErrorCode.SOCIAL_TOKEN_INVALID);
            }
            Key key = find(header.getKeyId());
            if (key == null) {
                throw new BusinessException(ErrorCode.SOCIAL_TOKEN_INVALID);
            }
            return key;
        }

        private synchronized Key find(String keyId) {
            Key key = keys.get(keyId);
            Instant now = clock.instant();
            if (key == null && !now.isBefore(fetchedAt.plus(properties.keysMinRefresh()))) {
                keys = fetch();
                fetchedAt = now;
                key = keys.get(keyId);
            }
            return key;
        }

        private Map<String, Key> fetch() {
            HttpRequest request = HttpRequest.newBuilder(rule(provider).jwksUrl())
                    .timeout(properties.keysTimeout())
                    .header("Accept", "application/json")
                    .GET().build();
            try {
                HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
                if (response.statusCode() != 200) {
                    throw new IOException("HTTP " + response.statusCode());
                }
                JwkSet set = Jwks.setParser().build().parse(response.body());
                Map<String, Key> result = new HashMap<>();
                for (Jwk<?> jwk : set.getKeys()) {
                    if (jwk.getId() != null && jwk.toKey() instanceof RSAPublicKey rsa) {
                        result.put(jwk.getId(), rsa);
                    }
                }
                log.info("{} 공개키 목록 갱신: {}개", provider, result.size());
                return result;
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new KeysUnavailableException(provider + " 공개키 목록을 받지 못함", e);
            } catch (IOException | RuntimeException e) {
                log.error("{} 공개키 목록을 받지 못함: {}", provider, e.toString());
                throw new KeysUnavailableException(provider + " 공개키 목록을 받지 못함", e);
            }
        }
    }
}
