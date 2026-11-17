package com.dayseye.server.project.dto;

import com.dayseye.server.page.domain.PageStatus;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.Map;

/** 페이지 상태별 개수 (검수 화면 진입 판단용). JSON 이름은 상태 값 그대로 (UPLOADED, OCR_DONE, …) */
public record PageCounts(
        @JsonProperty("UPLOADED") int uploaded,
        @JsonProperty("OCR_DONE") int ocrDone,
        @JsonProperty("PROOF_DONE") int proofDone,
        @JsonProperty("VERIFIED") int verified,
        @JsonProperty("RETAKE_REQUESTED") int retakeRequested,
        @JsonProperty("CORRECTION_PENDING") int correctionPending) {

    public static PageCounts of(Map<PageStatus, Integer> counts) {
        return new PageCounts(
                counts.getOrDefault(PageStatus.UPLOADED, 0),
                counts.getOrDefault(PageStatus.OCR_DONE, 0),
                counts.getOrDefault(PageStatus.PROOF_DONE, 0),
                counts.getOrDefault(PageStatus.VERIFIED, 0),
                counts.getOrDefault(PageStatus.RETAKE_REQUESTED, 0),
                counts.getOrDefault(PageStatus.CORRECTION_PENDING, 0));
    }

    public Progress progress() {
        int total = uploaded + ocrDone + proofDone + verified + retakeRequested + correctionPending;
        return Progress.of(total, verified);
    }
}
