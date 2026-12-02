package com.dayseye.server.book.dto;

/** 도서 정보 입력 규칙 (openapi.yaml BookCreateRequest·BookUpdateRequest) */
public final class BookRules {

    /** ISBN-10 또는 13, 하이픈 없이 */
    public static final String ISBN = "^(97[89])?[0-9]{9}[0-9X]$";
    public static final String ISBN_REASON = "ISBN 형식이 아닙니다";

    private BookRules() {
    }
}
