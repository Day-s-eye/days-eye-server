package com.dayseye.server.common.storage;

import java.time.OffsetDateTime;

/**
 * 파일 저장소. 파일 본문은 여기(S3)에만, DB에는 키만 저장한다 (CLAUDE.md 규칙 11).
 * 키 규칙은 ERD 상단 Note (예: projects/{projectId}/cover.jpg).
 */
public interface StorageService {

    void put(String key, byte[] content, String contentType);

    void delete(String key);

    /** 파일 내용을 읽는다 (텍스트 md 등 서버가 응답에 그대로 담는 작은 파일). 없으면 예외 */
    byte[] get(String key);

    /** UTF-8 텍스트 파일 (page_texts의 md) */
    default String getText(String key) {
        return new String(get(key), java.nio.charset.StandardCharsets.UTF_8);
    }

    /** UTF-8 텍스트 파일 저장 */
    default void putText(String key, String text, String contentType) {
        put(key, text.getBytes(java.nio.charset.StandardCharsets.UTF_8), contentType);
    }

    /** 내려받기용 presigned URL (5분 유효). 응답의 coverUrl, thumbUrl 등에 쓴다 */
    PresignedUrl presignGet(String key);

    /** 내려받기용 presigned URL (5분 유효). 브라우저가 fileName(한글 가능)으로 저장하도록 Content-Disposition을 붙인다 */
    PresignedUrl presignDownload(String key, String fileName);

    /** url과 만료 시각(서울 시간) */
    record PresignedUrl(String url, OffsetDateTime expiresAt) {
    }
}
