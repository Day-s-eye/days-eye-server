package com.dayseye.server.auth.dto;

/** @param maskedLoginId 앞 3자만 보이고 나머지는 * (전체 아이디는 메일로) */
public record FindLoginIdResponse(String maskedLoginId) {

    public static FindLoginIdResponse of(String loginId) {
        int visible = Math.min(3, loginId.length() - 1);
        return new FindLoginIdResponse(loginId.substring(0, visible) + "*".repeat(loginId.length() - visible));
    }
}
