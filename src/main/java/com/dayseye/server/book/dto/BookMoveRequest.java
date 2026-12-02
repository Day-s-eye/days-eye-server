package com.dayseye.server.book.dto;

import com.dayseye.server.common.json.RejectUnknownFields;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;

/** POST /projects/{projectId}/books/move. 정의되지 않은 필드는 400 (명세 additionalProperties: false) */
@RejectUnknownFields
public record BookMoveRequest(
        @NotEmpty(message = "1권 이상이어야 합니다")
        @Size(max = 100, message = "100권 이하")
        List<@NotNull(message = "필수 입력입니다") Long> bookIds) {
}
