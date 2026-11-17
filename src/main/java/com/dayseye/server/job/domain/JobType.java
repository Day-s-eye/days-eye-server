package com.dayseye.server.job.domain;

/** jobs.type. OCR·PROOFREAD는 페이지 단위, METADATA·HWP_EXPORT는 책 단위 */
public enum JobType {
    OCR,
    PROOFREAD,
    METADATA,
    HWP_EXPORT
}
