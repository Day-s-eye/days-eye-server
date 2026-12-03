package com.dayseye.server.page.dto;

import com.dayseye.server.common.json.RejectUnknownFields;
import jakarta.validation.constraints.NotNull;

/** POST /pages/{pageId}/move. 정의되지 않은 필드는 400 (명세 additionalProperties: false) */
@RejectUnknownFields
public record PageMoveRequest(@NotNull(message = "필수 입력입니다") Long targetBookId) {
}
