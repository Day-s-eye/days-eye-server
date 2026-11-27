package com.dayseye.server.admin.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import java.time.OffsetDateTime;

/** 전체 현황. 삭제된 프로젝트·책과 그 페이지·작업, 탈퇴한 사용자는 세지 않는다 */
public record AdminStats(UserCounts users, BookCounts booksByStatus, JobCounts jobsByStatus, long totalPages,
                         OffsetDateTime generatedAt) {

    public record UserCounts(long pending, long approved, long rejected) {
    }

    /** JSON 이름은 상태 값 그대로 */
    public record BookCounts(
            @JsonProperty("CAPTURING") long capturing,
            @JsonProperty("METADATA_RUNNING") long metadataRunning,
            @JsonProperty("METADATA_REVIEW") long metadataReview,
            @JsonProperty("CONVERTING") long converting,
            @JsonProperty("FINAL_REVIEW") long finalReview,
            @JsonProperty("COMPLETED") long completed) {
    }

    /** JSON 이름은 상태 값 그대로. PENDING은 운영 모니터링의 대기 작업 수와 같은 기준 */
    public record JobCounts(
            @JsonProperty("PENDING") long pending,
            @JsonProperty("RUNNING") long running,
            @JsonProperty("DONE") long done,
            @JsonProperty("FAILED") long failed,
            @JsonProperty("CANCELED") long canceled) {
    }
}
