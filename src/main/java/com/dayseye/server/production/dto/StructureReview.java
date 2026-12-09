package com.dayseye.server.production.dto;

import com.dayseye.server.user.dto.UserRef;
import java.time.OffsetDateTime;

/**
 * 쪽 하나의 구조 확인 상태 (openapi StructureReview).
 *
 * @param checkedBy       확인한 사람 (확인 안 했으면 null)
 * @param checkedAt       확인한 시각 (확인 안 했으면 null)
 * @param metadataVersion 확인할 때 본 구조 버전 (확인 안 했으면 null)
 */
public record StructureReview(long pageId, int seq, boolean checked, UserRef checkedBy, OffsetDateTime checkedAt,
                              Integer metadataVersion) {

    public static StructureReview unchecked(long pageId, int seq) {
        return new StructureReview(pageId, seq, false, null, null, null);
    }
}
