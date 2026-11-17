package com.dayseye.server.user.dto;

/** 다른 응답 안에서 사용자를 가리킬 때 (프로젝트 주인, 승인 처리자 등) */
public record UserRef(long id, String name) {
}
