package com.dayseye.server.auth.dto;

/** @param expiresIn 코드 유효 시간 (초, 600 = 10분) */
public record EmailCodeResponse(long expiresIn) {
}
