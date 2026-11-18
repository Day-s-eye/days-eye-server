package com.dayseye.server.page.dto;

import com.dayseye.server.project.dto.Progress;
import java.time.OffsetDateTime;
import java.util.List;

/**
 * 책 한 권의 페이지 목록 (순번 순, 페이징 없음).
 *
 * @param progress   updatedSince와 관계없이 책 전체 기준
 * @param serverTime 다음 폴링 때 updatedSince로 그대로 보내면 변경분만 받는다
 */
public record PageList(List<PageSummary> items, Progress progress, OffsetDateTime serverTime) {
}
