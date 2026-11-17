package com.dayseye.server.common.util;

/**
 * 검색어 부분 일치용 LIKE 패턴. 사용자가 넣은 %, _ 도 글자 그대로 찾도록 ! 를 앞에 붙인다 (JPQL: like :pattern escape '!').
 * 이스케이프 문자를 \ 로 하지 않는 이유: MySQL은 문자열 안의 \ 를 다시 해석해 SQL이 깨진다.
 * 대소문자는 DB 정렬 규칙(utf8mb4_0900_ai_ci)이 구분하지 않는다.
 */
public final class LikePattern {

    private LikePattern() {
    }

    /** 검색어가 비어 있으면 null (조건 없음) */
    public static String contains(String keyword) {
        if (keyword == null || keyword.isBlank()) {
            return null;
        }
        String escaped = keyword.strip()
                .replace("!", "!!")
                .replace("%", "!%")
                .replace("_", "!_");
        return "%" + escaped + "%";
    }
}
