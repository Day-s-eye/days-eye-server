package com.dayseye.server.auth.dto;

import java.util.Locale;

/**
 * 입력 규칙 (openapi.yaml components.schemas의 LoginId, Password, Email). 요청 DTO의 검증 애너테이션이 이 값을 쓴다.
 */
public final class InputRules {

    /** 영문 소문자·숫자 4~20자 */
    public static final String LOGIN_ID = "^[a-z0-9]{4,20}$";
    public static final String LOGIN_ID_REASON = "영문 소문자·숫자 4~20자";

    /** 8~64자, 영문·숫자·특수문자 각 1개 이상, ASCII 33~126만 (공백·한글 불가. BCrypt 72바이트 한계) */
    public static final String PASSWORD = "^(?=.*[A-Za-z])(?=.*[0-9])(?=.*[^A-Za-z0-9])[\\x21-\\x7E]{8,64}$";
    public static final String PASSWORD_REASON = "8~64자, 영문·숫자·특수문자 포함";

    /** 인증 코드 숫자 6자리 */
    public static final String CODE = "^[0-9]{6}$";
    public static final String CODE_REASON = "숫자 6자리";

    public static final String REQUIRED = "필수 입력입니다";
    public static final String EMAIL_REASON = "이메일 형식이 아닙니다";

    private InputRules() {
    }

    /** 이메일은 앞뒤 공백을 지우고 소문자로 저장·비교한다 */
    public static String normalizeEmail(String email) {
        return email == null ? null : email.strip().toLowerCase(Locale.ROOT);
    }
}
