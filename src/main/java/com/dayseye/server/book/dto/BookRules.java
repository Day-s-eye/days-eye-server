package com.dayseye.server.book.dto;

/** 도서 정보 입력 규칙 (openapi.yaml BookCreateRequest·BookUpdateRequest) */
public final class BookRules {

    /** ISBN-10 또는 13, 하이픈 없이 */
    public static final String ISBN = "^(97[89])?[0-9]{9}[0-9X]$";
    public static final String ISBN_REASON = "ISBN 형식이 아닙니다";

    /** 출판 연도 범위 */
    public static final int YEAR_MIN = 1000;
    public static final int YEAR_MAX = 2100;
    public static final String YEAR_REASON = "1000~2100";

    private BookRules() {
    }
}
