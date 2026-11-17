package com.dayseye.server.project.dto;

/**
 * 진행률 = 검증 완료(VERIFIED) 페이지 수 / 전체 페이지 수. 저장하지 않고 페이지 상태 집계로 계산한다.
 *
 * @param percent 0~100, 소수점 버림. 페이지가 없으면 0
 */
public record Progress(int totalPages, int verifiedPages, int percent) {

    public static Progress of(int totalPages, int verifiedPages) {
        int percent = totalPages == 0 ? 0 : (int) ((long) verifiedPages * 100 / totalPages);
        return new Progress(totalPages, verifiedPages, percent);
    }
}
