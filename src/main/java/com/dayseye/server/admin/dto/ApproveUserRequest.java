package com.dayseye.server.admin.dto;

import com.dayseye.server.common.json.RejectUnknownFields;
import com.dayseye.server.user.domain.UserRole;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** POST /admin/users/{userId}/approve. 정의되지 않은 필드는 400 (명세 additionalProperties: false) */
@RejectUnknownFields
public record ApproveUserRequest(
        @NotNull(message = "필수 입력입니다") UserRole role,
        @NotBlank(message = "필수 입력입니다") @Size(max = 100, message = "1~100자") String org) {
}
