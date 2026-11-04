package com.dayseye.server.common.storage;

import java.time.OffsetDateTime;

/**
 * 파일 저장소. 파일 본문은 여기(S3)에만, DB에는 키만 저장한다 (CLAUDE.md 규칙 11).
 * 키 규칙은 ERD 상단 Note (예: projects/{projectId}/cover.jpg).
 */
public interface StorageService {

    void put(String key, byte[] content, String contentType);

    void delete(String key);

    /** 내려받기용 presigned URL (5분 유효). 응답의 coverUrl, thumbUrl 등에 쓴다 */
    PresignedUrl presignGet(String key);

    /** url과 만료 시각(서울 시간) */
    record PresignedUrl(String url, OffsetDateTime expiresAt) {
    }
}
