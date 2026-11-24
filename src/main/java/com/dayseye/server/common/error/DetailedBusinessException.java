package com.dayseye.server.common.error;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 오류 응답에 추가 필드 하나를 더 담는 예외. 응답 모양: { code, message, fields, <name>: value }
 * - 409 SEQ_DUPLICATE·VERSION_CONFLICT의 latest (ConflictWithLatestException)
 * - 409 PAGES_NOT_VERIFIED의 blocking
 */
public class DetailedBusinessException extends BusinessException {

    private final String name;
    private final transient Object value;

    public DetailedBusinessException(ErrorCode errorCode, List<ErrorResponse.FieldError> fields, String name, Object value) {
        super(errorCode, fields);
        this.name = name;
        this.value = value;
    }

    @Override
    public Object responseBody() {
        ErrorResponse base = (ErrorResponse) super.responseBody();
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("code", base.code());
        body.put("message", base.message());
        body.put("fields", base.fields());
        body.put(name, value);
        return body;
    }
}
