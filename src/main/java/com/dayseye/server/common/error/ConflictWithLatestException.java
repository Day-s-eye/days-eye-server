package com.dayseye.server.common.error;

import java.util.List;

/**
 * 409 응답에 최신본(latest)을 함께 담는 예외. 명세의 SeqConflictResponse(SEQ_DUPLICATE), TextConflictResponse(VERSION_CONFLICT) 등.
 * 응답 모양: { code, message, fields, latest }
 */
public class ConflictWithLatestException extends BusinessException {

    private final transient Object latest;

    public ConflictWithLatestException(ErrorCode errorCode, List<ErrorResponse.FieldError> fields, Object latest) {
        super(errorCode, fields);
        this.latest = latest;
    }

    public static ConflictWithLatestException of(ErrorCode errorCode, String field, String reason, Object latest) {
        return new ConflictWithLatestException(errorCode, List.of(new ErrorResponse.FieldError(field, reason)), latest);
    }

    @Override
    public Object responseBody() {
        ErrorResponse base = (ErrorResponse) super.responseBody();
        return new Body(base.code(), base.message(), base.fields(), latest);
    }

    public record Body(String code, String message, List<ErrorResponse.FieldError> fields, Object latest) {
    }
}
