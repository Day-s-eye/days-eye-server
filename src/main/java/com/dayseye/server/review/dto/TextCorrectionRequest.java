package com.dayseye.server.review.dto;

import com.dayseye.server.common.json.RejectUnknownFields;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * POST /pages/{pageId}/texts. 정의되지 않은 필드는 400 (명세 additionalProperties: false).
 * 글자가 없는 쪽(그림만 있거나 빈 면)을 위해 빈 본문도 받는다 (2026-11-18 결정).
 *
 * @param baseVersion 수정을 시작할 때 본 latestText.version
 */
@RejectUnknownFields
public record TextCorrectionRequest(
        @NotNull(message = "필수 입력입니다") @Min(value = 1, message = "1 이상이어야 합니다") Integer baseVersion,
        @NotNull(message = "필수 입력입니다") @Size(max = 50000, message = "50000자 이하") String content) {
}
