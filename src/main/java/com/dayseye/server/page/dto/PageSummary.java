package com.dayseye.server.page.dto;

import com.dayseye.server.page.domain.CaptureMode;
import com.dayseye.server.page.domain.PageStatus;
import com.dayseye.server.page.domain.ReviewResult;
import java.time.OffsetDateTime;

/** 페이지 목록 한 줄, 업로드·재촬영 응답 (openapi PageSummary) */
public record PageSummary(
        long id,
        int seq,
        PageStatus status,
        ReviewResult reviewResult,
        String detectedPageNo,
        boolean proofSkipped,
        int imageVersion,
        CaptureMode captureMode,
        String clientRef,
        String thumbUrl,
        PageJob processing,
        OffsetDateTime updatedAt) {
}
