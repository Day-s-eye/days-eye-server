package com.dayseye.server.admin.dto;

import com.dayseye.server.common.json.RejectUnknownFields;
import com.dayseye.server.user.domain.UserRole;
import jakarta.validation.constraints.NotNull;

/** PUT /admin/users/{userId}/role. 정의되지 않은 필드는 400 (명세 additionalProperties: false) */
@RejectUnknownFields
public record ChangeRoleRequest(@NotNull(message = "필수 입력입니다") UserRole role) {
}
