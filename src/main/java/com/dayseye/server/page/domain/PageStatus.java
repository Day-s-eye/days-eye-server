package com.dayseye.server.page.domain;

/** pages.status (상태 전이는 CLAUDE.md "상태 전이" 절) */
public enum PageStatus {
    UPLOADED,
    OCR_DONE,
    PROOF_DONE,
    VERIFIED,
    RETAKE_REQUESTED,
    CORRECTION_PENDING;

    /**
     * 판정(O/X)할 수 있는 상태: 검수 대기, 판정 변경, 재촬영 대기(잘못 누른 재촬영 요청 되돌리기, 2026-12-02).
     * 재촬영 대기는 검수 대기·확인 완료에서만 오므로 현재 사진의 텍스트가 이미 있다
     */
    public boolean isReviewable() {
        return this == PROOF_DONE || this == VERIFIED || this == RETAKE_REQUESTED;
    }

    /** 텍스트를 고칠 수 있는 상태: 검수 대기, 정정 대기 (VERIFIED는 먼저 판정을 바꿔야 함) */
    public boolean isCorrectable() {
        return this == PROOF_DONE || this == CORRECTION_PENDING;
    }
}
