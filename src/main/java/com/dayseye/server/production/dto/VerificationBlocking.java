package com.dayseye.server.production.dto;

import java.util.List;

/**
 * 409 PAGES_NOT_VERIFIED의 blocking: 검증 완료를 막는 것들.
 *
 * @param notVerified     아직 O 판정이 안 된 페이지 (재촬영 요청 제외)
 * @param retakeRequested 재촬영 대기 페이지
 * @param missingSeqs     1부터 마지막 순번 사이에 비어 있는 순번 (촬영 누락)
 * @param noPages         페이지가 하나도 없음
 */
public record VerificationBlocking(List<PageRef> notVerified, List<PageRef> retakeRequested, List<Integer> missingSeqs,
                                   boolean noPages) {

    public boolean isBlocked() {
        return noPages || !notVerified.isEmpty() || !retakeRequested.isEmpty() || !missingSeqs.isEmpty();
    }
}
