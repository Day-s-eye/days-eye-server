package com.dayseye.server.auth.repository;

/** 여러 사용자의 아이디를 한 번에 읽을 때 (관리자 사용자 목록) */
public record UserLoginId(Long userId, String loginId) {
}
