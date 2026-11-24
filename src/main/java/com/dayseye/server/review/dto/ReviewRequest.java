package com.dayseye.server.review.dto;

import com.dayseye.server.common.json.RejectUnknownFields;
import com.dayseye.server.page.domain.ReviewResult;
import jakarta.validation.constraints.NotNull;

/** POST /pages/{pageId}/review. 정의되지 않은 필드는 400 (명세 additionalProperties: false) */
@RejectUnknownFields
public record ReviewRequest(@NotNull(message = "필수 입력입니다") ReviewResult result) {
}
