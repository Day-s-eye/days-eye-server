package com.dayseye.server.admin.dto;

import com.dayseye.server.common.json.RejectUnknownFields;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** POST /admin/users/{userId}/reject. 정의되지 않은 필드는 400 (명세 additionalProperties: false) */
@RejectUnknownFields
public record RejectUserRequest(@NotBlank(message = "필수 입력입니다") @Size(max = 255, message = "1~255자") String reason) {
}
