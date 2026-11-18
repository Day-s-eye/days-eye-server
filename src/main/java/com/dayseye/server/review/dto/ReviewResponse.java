package com.dayseye.server.review.dto;

import com.dayseye.server.page.dto.PageSummary;
import com.dayseye.server.project.dto.Progress;

/** 판정 결과: 바뀐 페이지와 갱신된 진행률 */
public record ReviewResponse(PageSummary page, Progress progress) {
}
