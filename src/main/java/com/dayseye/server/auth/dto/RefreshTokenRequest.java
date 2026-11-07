package com.dayseye.server.auth.dto;

import jakarta.validation.constraints.NotBlank;

/** POST /auth/refresh, POST /auth/logout */
public record RefreshTokenRequest(@NotBlank(message = InputRules.REQUIRED) String refreshToken) {
}
