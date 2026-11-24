package com.dayseye.server.review.dto;

import com.dayseye.server.page.domain.PageStatus;
import com.dayseye.server.page.dto.TextVersion;

/** 새로 저장한 버전과 바뀐 페이지 상태 (정정 대기였으면 PROOF_DONE) */
public record TextCorrectionResponse(TextVersion text, PageStatus pageStatus) {
}
