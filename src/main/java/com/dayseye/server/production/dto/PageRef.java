package com.dayseye.server.production.dto;

import com.dayseye.server.page.domain.PageStatus;

/** 검증 완료를 막는 페이지 */
public record PageRef(long pageId, int seq, PageStatus status) {
}
