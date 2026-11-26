package com.dayseye.server.production.dto;

import com.dayseye.server.common.json.RejectUnknownFields;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

/** POST /projects/{projectId}/final-approve. bookFileVersion은 제작 담당자가 미리보기로 확인한 완성 파일 버전 */
@RejectUnknownFields
public record ApproveBookRequest(
        @NotNull(message = "필수 입력입니다") @Min(value = 1, message = "1 이상이어야 합니다") Integer bookFileVersion) {
}
