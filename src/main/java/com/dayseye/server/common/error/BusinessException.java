package com.dayseye.server.common.error;

import java.util.List;

/**
 * 규칙 위반을 알리는 예외. 서비스에서 던지면 GlobalExceptionHandler가 ErrorCode의 상태 코드·메시지로 응답한다.
 * 예: throw new BusinessException(ErrorCode.PROJECT_NOT_FOUND);
 */
public class BusinessException extends RuntimeException {

    private final ErrorCode errorCode;
    private final List<ErrorResponse.FieldError> fields;

    public BusinessException(ErrorCode errorCode) {
        this(errorCode, List.of());
    }

    public BusinessException(ErrorCode errorCode, List<ErrorResponse.FieldError> fields) {
        super(errorCode.name());
        this.errorCode = errorCode;
        this.fields = List.copyOf(fields);
    }

    public static BusinessException withField(ErrorCode errorCode, String field, String reason) {
        return new BusinessException(errorCode, List.of(new ErrorResponse.FieldError(field, reason)));
    }

    public ErrorCode errorCode() {
        return errorCode;
    }

    /** 응답 본문. 최신본(latest) 같은 추가 필드가 필요한 예외는 이 메서드를 바꿔 쓴다 (5단계 이후) */
    public Object responseBody() {
        return ErrorResponse.of(errorCode, fields);
    }
}
