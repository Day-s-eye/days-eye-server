package com.dayseye.server.page.dto;

import com.dayseye.server.page.domain.PageStatus;
import com.dayseye.server.page.domain.ReviewResult;
import com.dayseye.server.user.dto.UserRef;
import java.time.OffsetDateTime;

/**
 * 페이지 상세 (openapi PageDetail). 텍스트는 모두 현재 사진 기준이다.
 *
 * @param ocrText    현재 사진의 OCR 결과. 아직 없으면 null (processing으로 상태 확인)
 * @param proofText  현재 사진의 교열 결과. 아직 없거나 교열을 건너뛰었으면 null
 * @param latestText 현재 사진 기준 최신 버전 (사람이 고친 것 포함). 정정할 때 이 version을 baseVersion으로 보낸다
 */
public record PageDetail(
        long id,
        long projectId,
        int seq,
        PageStatus status,
        ReviewResult reviewResult,
        UserRef reviewedBy,
        OffsetDateTime reviewedAt,
        String detectedPageNo,
        boolean proofSkipped,
        PageImageInfo image,
        TextVersion ocrText,
        TextVersion proofText,
        TextVersion latestText,
        PageJob processing,
        Long prevPageId,
        Long nextPageId,
        OffsetDateTime updatedAt) {
}
