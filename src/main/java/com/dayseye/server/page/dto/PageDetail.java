package com.dayseye.server.page.dto;

import com.dayseye.server.page.domain.PageStatus;
import com.dayseye.server.page.domain.ReviewResult;
import com.dayseye.server.user.dto.UserRef;
import java.time.OffsetDateTime;
import java.util.List;

/**
 * 페이지 상세 (openapi PageDetail). 텍스트는 모두 현재 사진 기준이다.
 *
 * @param ocrText    현재 사진의 OCR 결과. 아직 없으면 null (processing으로 상태 확인)
 * @param proofText  현재 사진의 교열 결과. 아직 없거나 교열을 건너뛰었으면 null
 * @param latestText 현재 사진 기준 최신 버전 (사람이 고친 것 포함). 정정할 때 이 version을 baseVersion으로 보낸다
 * @param wordConfidences latestText에서 OCR 글자가 그대로 남은 낱말과 OCR 신뢰도 (없으면 빈 목록)
 */
public record PageDetail(
        long id,
        long bookId,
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
        List<WordConfidence> wordConfidences,
        OffsetDateTime updatedAt) {
}
