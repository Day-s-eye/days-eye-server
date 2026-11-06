package com.dayseye.server.common.ratelimit;

import jakarta.servlet.http.HttpServletRequest;

/**
 * 요청한 사람의 IP. 운영에서는 CloudFront를 거쳐 들어오므로 X-Forwarded-For의 마지막 값(CloudFront가 붙인 접속자 IP)을 쓴다.
 * 앞쪽 값은 접속자가 마음대로 넣을 수 있어 믿지 않는다. 헤더가 없으면(로컬에서 직접 호출) 연결된 주소.
 */
public final class ClientIp {

    private static final String FORWARDED_FOR = "X-Forwarded-For";

    private ClientIp() {
    }

    public static String of(HttpServletRequest request) {
        String forwarded = request.getHeader(FORWARDED_FOR);
        if (forwarded != null) {
            String[] parts = forwarded.split(",");
            for (int i = parts.length - 1; i >= 0; i--) {
                String candidate = parts[i].strip();
                if (!candidate.isEmpty()) {
                    return candidate;
                }
            }
        }
        return request.getRemoteAddr();
    }
}
