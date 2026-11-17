package com.dayseye.server.project.domain;

/** projects.status: 촬영·검수 중 → 메타데이터 생성 중 → DAISY 구조 검수 → HWP 변환 중 → 관장 승인 대기 → 완료 */
public enum ProjectStatus {
    CAPTURING,
    METADATA_RUNNING,
    METADATA_REVIEW,
    CONVERTING,
    FINAL_REVIEW,
    COMPLETED
}
