package com.dayseye.server.production.dto;

/** NOT_STARTED 검증 완료 전, PROCESSING 생성 중, FAILED 생성 실패, READY 조회 가능 */
public enum MetadataStatus {
    NOT_STARTED,
    PROCESSING,
    FAILED,
    READY
}
