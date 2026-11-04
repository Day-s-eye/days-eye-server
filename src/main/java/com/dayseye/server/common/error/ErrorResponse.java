package com.dayseye.server.common.error;

import java.util.List;

/**
 * 실패 응답 형식 (openapi.yaml ErrorResponse). fields는 없으면 빈 배열.
 * 오류 코드 enum과 전역 예외 핸들러는 2단계(공통 모듈)에서 추가한다.
 */
public record ErrorResponse(String code, String message, List<FieldError> fields) {

    public record FieldError(String field, String reason) {
    }

    public static ErrorResponse of(String code, String message) {
        return new ErrorResponse(code, message, List.of());
    }
}
