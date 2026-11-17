package com.dayseye.server.common.health;

import java.time.OffsetDateTime;

/** openapi.yaml HealthResponse: status·db는 UP|DOWN, version은 서버 빌드 버전, time은 서울 시간 */
public record HealthResponse(String status, String db, String version, OffsetDateTime time) {
}
