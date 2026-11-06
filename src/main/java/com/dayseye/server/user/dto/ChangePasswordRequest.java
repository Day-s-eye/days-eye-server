package com.dayseye.server.user.dto;

import com.dayseye.server.auth.dto.InputRules;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** PUT /users/me/password. 새 비밀번호 규칙을 먼저 확인하고, 그다음 현재 비밀번호를 확인한다 */
public record ChangePasswordRequest(
        @NotBlank(message = InputRules.REQUIRED)
        @Size(max = 64, message = "64자 이하")
        String currentPassword,

        @NotNull(message = InputRules.REQUIRED)
        @Pattern(regexp = InputRules.PASSWORD, message = InputRules.PASSWORD_REASON)
        String newPassword) {
}
