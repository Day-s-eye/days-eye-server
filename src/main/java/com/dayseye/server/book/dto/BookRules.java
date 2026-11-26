package com.dayseye.server.project.dto;

/** 도서 정보 입력 규칙 (openapi.yaml ProjectCreateRequest·ProjectUpdateRequest) */
final class ProjectRules {

    /** ISBN-10 또는 13, 하이픈 없이 */
    static final String ISBN = "^(97[89])?[0-9]{9}[0-9X]$";
    static final String ISBN_REASON = "ISBN 형식이 아닙니다";

    private ProjectRules() {
    }
}
