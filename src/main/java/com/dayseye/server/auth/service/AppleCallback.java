package com.dayseye.server.auth.service;

import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * Android 앱의 애플 로그인 결과 전달 (POST /auth/apple/callback).
 * Android에는 애플 로그인 기능이 없어 앱(sign_in_with_apple 패키지)이 애플 웹 로그인을 열고, 애플은 결과를 이 주소로 보낸다(form_post).
 * 서버는 받은 값을 그대로 앱의 intent 주소로 넘기기만 한다. 토큰 확인은 앱이 이어서 부르는 POST /auth/social/apple에서 한다.
 */
@Component
@RequiredArgsConstructor
public class AppleCallback {

    /** 애플이 보내는 값 중 앱에 넘기는 것 (그 밖의 값은 버린다) */
    private static final List<String> FIELDS = List.of("code", "id_token", "state", "user", "error");

    private final SocialProperties properties;

    /** intent://callback?{받은 값}#Intent;package={앱 패키지};scheme=signinwithapple;end */
    public URI appRedirect(Map<String, String> form) {
        String query = FIELDS.stream()
                .filter(name -> form.get(name) != null)
                .map(name -> name + "=" + URLEncoder.encode(form.get(name), StandardCharsets.UTF_8))
                .collect(Collectors.joining("&"));
        String androidPackage = properties.apple().androidPackage();
        String packagePart = androidPackage == null || androidPackage.isBlank() ? "" : "package=" + androidPackage + ";";
        return URI.create("intent://callback?" + query + "#Intent;" + packagePart + "scheme=signinwithapple;end");
    }
}
