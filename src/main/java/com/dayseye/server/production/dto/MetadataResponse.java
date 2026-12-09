package com.dayseye.server.production.dto;

import com.dayseye.server.production.domain.MetadataSource;
import com.dayseye.server.book.dto.BookJob;
import com.dayseye.server.user.dto.UserRef;
import java.time.OffsetDateTime;
import java.util.List;

/**
 * 메타데이터 조회·수정 응답. 아직 없으면 404가 아니라 status로 처리 상태를 알린다.
 *
 * @param createdBy 검수자가 고친 버전(HUMAN)이면 고친 사람
 * @param checks    워커가 남긴 확인할 곳과 이유 (없으면 빈 목록)
 * @param job       PROCESSING·FAILED일 때 작업 정보, 그 외 null
 */
public record MetadataResponse(MetadataStatus status, Integer version, MetadataSource source, UserRef createdBy,
                               OffsetDateTime createdAt, MetadataDocument document, int needsCheckCount,
                               List<MetadataCheck> checks, BookJob job) {

    public static MetadataResponse notReady(MetadataStatus status, BookJob job) {
        return new MetadataResponse(status, null, null, null, null, null, 0, List.of(), job);
    }
}
