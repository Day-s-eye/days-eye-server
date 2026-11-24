package com.dayseye.server.admin.dto;

import java.time.OffsetDateTime;

/**
 * 작업의 시도 한 번 (openapi JobAttempt).
 *
 * @param result SUCCESS·FAILED·TIMEOUT·CANCELED. 진행 중이면 null
 */
public record JobAttemptView(int attemptNo, String workerId, String result, String errorMessage, OffsetDateTime startedAt,
                             OffsetDateTime finishedAt) {
}
