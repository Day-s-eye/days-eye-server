package com.dayseye.server.page.dto;

import java.time.OffsetDateTime;

/** 409 SEQ_DUPLICATE의 latest: 이미 등록된 페이지. 앱은 재전송한 사진이 이미 저장됐는지 이것으로 판단한다 */
public record SeqLatest(long pageId, int seq, int imageVersion, OffsetDateTime uploadedAt, String clientRef) {
}
