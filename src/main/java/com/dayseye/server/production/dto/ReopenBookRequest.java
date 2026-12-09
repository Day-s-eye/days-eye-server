package com.dayseye.server.production.dto;

import com.dayseye.server.common.json.RejectUnknownFields;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * POST /books/{bookId}/reopen. 정의되지 않은 필드는 400 (명세 additionalProperties: false).
 *
 * @param reason 다시 여는 이유 (기록용, 서버 로그에 남김)
 */
@RejectUnknownFields
public record ReopenBookRequest(
        @NotBlank(message = "필수 입력입니다") @Size(max = 500, message = "500자 이하") String reason) {
}
