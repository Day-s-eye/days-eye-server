package com.dayseye.server.common.error;

import java.util.List;

/**
 * 409 응답에 최신본(latest)을 함께 담는 예외. 명세의 SeqConflictResponse(SEQ_DUPLICATE),
 * TextConflictResponse·MetadataConflictResponse(VERSION_CONFLICT).
 */
public class ConflictWithLatestException extends DetailedBusinessException {

    public ConflictWithLatestException(ErrorCode errorCode, List<ErrorResponse.FieldError> fields, Object latest) {
        super(errorCode, fields, "latest", latest);
    }

    public static ConflictWithLatestException of(ErrorCode errorCode, String field, String reason, Object latest) {
        return new ConflictWithLatestException(errorCode, List.of(new ErrorResponse.FieldError(field, reason)), latest);
    }
}
