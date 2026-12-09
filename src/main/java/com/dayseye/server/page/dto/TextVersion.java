package com.dayseye.server.page.dto;

import com.dayseye.server.page.domain.TextKind;
import com.dayseye.server.user.dto.UserRef;
import java.time.OffsetDateTime;
import java.util.List;

/**
 * 텍스트 한 버전 (openapi TextVersion). 본문(md)은 JSON에 그대로 담는다.
 *
 * @param confidence   OCR·교열 신뢰도 (0~1). 사람이 고친 것은 null
 * @param imageVersion 어느 사진 버전에서 나온 텍스트인지
 * @param createdBy    사람이 고친 것만, 그 외 null
 * @param marks        교열 결과(PROOF)에서 교열 워커가 확인하라고 짚은 자리. 다른 종류는 빈 목록
 */
public record TextVersion(int version, TextKind kind, String content, Double confidence, int imageVersion,
                          UserRef createdBy, OffsetDateTime createdAt, List<TextMark> marks) {
}
