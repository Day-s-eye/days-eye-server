package com.dayseye.server.auth.service;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import java.net.URI;
import java.time.Duration;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * 구글·애플 로그인 설정 (app.social).
 *
 * @param google          구글 ID 토큰 확인 규칙
 * @param apple           애플 ID 토큰 확인 규칙과 Android 앱 애플 로그인 결과 전달
 * @param signupTokenTtl  처음 소셜 로그인한 사람에게 주는 가입 토큰의 유효 시간 (10분)
 * @param keysTimeout     공개키 목록을 받아 올 때의 제한 시간
 * @param keysMinRefresh  모르는 키가 와서 공개키 목록을 다시 받을 때의 최소 간격 (위조 토큰으로 외부 호출이 몰리지 않게)
 * @param clockSkew       기기·서버 시각 차이 허용
 */
@Validated
@ConfigurationProperties("app.social")
public record SocialProperties(
        @Valid @NotNull Provider google,
        @Valid @NotNull Apple apple,
        @NotNull Duration signupTokenTtl,
        @NotNull Duration keysTimeout,
        @NotNull Duration keysMinRefresh,
        @NotNull Duration clockSkew) {

    /**
     * @param clientIds ID 토큰의 aud로 허용할 값 (운영은 .env의 GOOGLE_CLIENT_IDS, 쉼표로 여러 개). 구글: 웹 클라이언트 ID, iOS 클라이언트 ID
     * @param issuers   허용할 iss
     * @param jwksUrl   공개키 목록 주소
     */
    public record Provider(@NotEmpty List<String> clientIds, @NotEmpty List<String> issuers, @NotNull URI jwksUrl) {
    }

    /**
     * @param clientIds      ID 토큰의 aud로 허용할 값 (운영은 .env의 APPLE_CLIENT_IDS). iOS 앱 번들 ID, 웹·Android용 Services ID
     * @param issuers        허용할 iss
     * @param jwksUrl        공개키 목록 주소
     * @param androidPackage Android 앱 패키지 이름 (applicationId). 애플 결과를 앱으로 넘기는 intent 주소에 넣는다.
     *                       비어 있으면 package를 빼고 보낸다 (그 주소를 받는 앱이 하나뿐이면 동작)
     */
    public record Apple(@NotEmpty List<String> clientIds, @NotEmpty List<String> issuers, @NotNull URI jwksUrl,
                        String androidPackage) {

        public Provider asProvider() {
            return new Provider(clientIds, issuers, jwksUrl);
        }
    }
}
