package com.dayseye.server.admin.dto;

import java.util.List;

/** 관리자 사용자 목록 한 페이지 */
public record AdminUserPage(List<AdminUser> items, int page, int size, long totalCount) {
}
