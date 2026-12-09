package com.dayseye.server.production.dto;

import com.dayseye.server.common.json.RejectUnknownFields;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

/**
 * POST /pages/{pageId}/structure-review. 정의되지 않은 필드는 400 (명세 additionalProperties: false).
 *
 * @param checked         true 확인, false 확인 해제
 * @param metadataVersion 확인할 때 본 구조 버전. 최신이 아니면 409 VERSION_CONFLICT
 */
@RejectUnknownFields
public record StructureReviewRequest(
        @NotNull(message = "필수 입력입니다") Boolean checked,
        @NotNull(message = "필수 입력입니다") @Min(value = 1, message = "1 이상이어야 합니다") Integer metadataVersion) {
}
