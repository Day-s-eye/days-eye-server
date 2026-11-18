package com.dayseye.server.page.domain;

/** pages.review_result. O → VERIFIED, X_PHOTO → RETAKE_REQUESTED, X_TEXT → CORRECTION_PENDING */
public enum ReviewResult {
    O(PageStatus.VERIFIED),
    X_PHOTO(PageStatus.RETAKE_REQUESTED),
    X_TEXT(PageStatus.CORRECTION_PENDING);

    private final PageStatus nextStatus;

    ReviewResult(PageStatus nextStatus) {
        this.nextStatus = nextStatus;
    }

    /** 이 판정을 받은 페이지의 다음 상태 */
    public PageStatus nextStatus() {
        return nextStatus;
    }
}
