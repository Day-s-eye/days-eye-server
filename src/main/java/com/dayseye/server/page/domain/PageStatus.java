package com.dayseye.server.page.domain;

/** pages.status (상태 전이는 CLAUDE.md "상태 전이" 절. 페이지 API는 5단계) */
public enum PageStatus {
    UPLOADED,
    OCR_DONE,
    PROOF_DONE,
    VERIFIED,
    RETAKE_REQUESTED,
    CORRECTION_PENDING
}
