package com.dayseye.server.book.dto;

import com.dayseye.server.common.error.BusinessException;
import com.dayseye.server.common.error.ErrorCode;
import com.dayseye.server.common.error.ErrorResponse.FieldError;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import tools.jackson.databind.JsonNode;

/**
 * 도서 정보 수정 요청을 검사한 결과. 각 필드는 안 보냈으면 null, 보냈으면 Change(값) (값이 null이면 지움).
 * 규칙 (명세 updateBook)
 * - 보낸 필드만 바뀐다. 아무 필드도 없으면 400
 * - title은 null로 지울 수 없다. author, publisher, isbn, publishYear는 null을 보내면 지운다
 * - status나 정의되지 않은 필드를 보내면 무시하지 않고 400 (상태는 단계 API로만 바뀐다)
 */
public record BookUpdate(Change title, Change author, Change publisher, Change isbn, YearChange publishYear) {

    public record Change(String value) {
    }

    /** 출판 연도 변경 (값이 null이면 지움) */
    public record YearChange(Integer value) {
    }

    private static final Pattern ISBN = Pattern.compile(BookRules.ISBN);

    public static BookUpdate parse(JsonNode body) {
        if (body == null || !body.isObject()) {
            throw new BusinessException(ErrorCode.INVALID_INPUT);
        }
        List<FieldError> errors = new ArrayList<>();
        Change title = null;
        Change author = null;
        Change publisher = null;
        Change isbn = null;
        YearChange publishYear = null;
        for (Map.Entry<String, JsonNode> entry : body.properties()) {
            String field = entry.getKey();
            JsonNode value = entry.getValue();
            switch (field) {
                case "title" -> title = required(field, value, 255, errors);
                case "author" -> author = optional(field, value, 255, errors);
                case "publisher" -> publisher = optional(field, value, 255, errors);
                case "isbn" -> isbn = isbn(value, errors);
                case "publishYear" -> publishYear = year(value, errors);
                case "status" -> errors.add(new FieldError("status", "상태는 수정할 수 없습니다. 단계별 API를 사용하세요"));
                default -> errors.add(new FieldError(field, "정의되지 않은 필드입니다"));
            }
        }
        if (!errors.isEmpty()) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, errors);
        }
        if (title == null && author == null && publisher == null && isbn == null && publishYear == null) {
            throw new BusinessException(ErrorCode.INVALID_INPUT);
        }
        return new BookUpdate(title, author, publisher, isbn, publishYear);
    }

    private static Change required(String field, JsonNode value, int maxLength, List<FieldError> errors) {
        if (value.isNull()) {
            errors.add(new FieldError(field, "비울 수 없습니다"));
            return null;
        }
        Change change = text(field, value, maxLength, errors);
        if (change != null && change.value().isBlank()) {
            errors.add(new FieldError(field, "1~" + maxLength + "자"));
            return null;
        }
        return change;
    }

    private static Change optional(String field, JsonNode value, int maxLength, List<FieldError> errors) {
        return value.isNull() ? new Change(null) : text(field, value, maxLength, errors);
    }

    private static Change isbn(JsonNode value, List<FieldError> errors) {
        if (value.isNull()) {
            return new Change(null);
        }
        Change change = text("isbn", value, 20, errors);
        if (change != null && !ISBN.matcher(change.value()).matches()) {
            errors.add(new FieldError("isbn", BookRules.ISBN_REASON));
            return null;
        }
        return change;
    }

    private static YearChange year(JsonNode value, List<FieldError> errors) {
        if (value.isNull()) {
            return new YearChange(null);
        }
        if (!value.isIntegralNumber() || !value.canConvertToInt()
                || value.asInt() < BookRules.YEAR_MIN || value.asInt() > BookRules.YEAR_MAX) {
            errors.add(new FieldError("publishYear", BookRules.YEAR_REASON));
            return null;
        }
        return new YearChange(value.asInt());
    }

    private static Change text(String field, JsonNode value, int maxLength, List<FieldError> errors) {
        if (!value.isString()) {
            errors.add(new FieldError(field, "문자열이어야 합니다"));
            return null;
        }
        String text = value.asString();
        if (text.length() > maxLength) {
            errors.add(new FieldError(field, maxLength + "자 이하"));
            return null;
        }
        return new Change(text);
    }
}
