package com.dayseye.server.production.dto;

import com.dayseye.server.common.json.RejectUnknownFields;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

/**
 * PUT /projects/{projectId}/metadata. 정의되지 않은 필드는 400 (명세 additionalProperties: false).
 *
 * @param baseVersion 수정을 시작할 때 본 version
 */
@RejectUnknownFields
public record MetadataUpdateRequest(
        @NotNull(message = "필수 입력입니다") @Min(value = 1, message = "1 이상이어야 합니다") Integer baseVersion,
        @Valid @NotNull(message = "필수 입력입니다") MetadataDocument document) {
}
