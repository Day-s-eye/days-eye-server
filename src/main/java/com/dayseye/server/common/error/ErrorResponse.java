package com.dayseye.server.common.error;

import java.util.List;

/**
 * 실패 응답 형식 (openapi.yaml ErrorResponse). 모든 실패 응답은 이 모양 하나로 통일한다.
 * fields는 입력 항목별 오류이고, 없으면 빈 배열이다.
 */
public record ErrorResponse(String code, String message, List<FieldError> fields) {

    public record FieldError(String field, String reason) {
    }

    public static ErrorResponse of(ErrorCode errorCode) {
        return new ErrorResponse(errorCode.name(), errorCode.message(), List.of());
    }

    public static ErrorResponse of(ErrorCode errorCode, List<FieldError> fields) {
        return new ErrorResponse(errorCode.name(), errorCode.message(), List.copyOf(fields));
    }
}
