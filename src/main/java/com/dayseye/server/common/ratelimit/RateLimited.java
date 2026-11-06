package com.dayseye.server.common.ratelimit;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 같은 IP의 요청 수를 제한할 API에 붙인다 (비로그인 인증 API: 가입, 로그인, 인증 코드, 아이디 찾기, 비밀번호 재설정).
 * 한도는 app.rate-limit.per-ip-per-minute (기본 20회/분). 넘으면 429 TOO_MANY_REQUESTS.
 * API마다 따로 센다 (value가 API 이름). 로그인을 여러 번 틀린 사람이 비밀번호 재설정까지 막히지 않도록.
 */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
public @interface RateLimited {

    /** 횟수를 따로 셀 API 이름 (예: "login") */
    String value();
}
