package com.dayseye.server.auth.repository;

import com.dayseye.server.auth.domain.SocialProvider;

/** 여러 사용자의 소셜 계정을 한 번에 읽을 때 (관리자 사용자 목록) */
public record UserProvider(Long userId, SocialProvider provider) {
}
