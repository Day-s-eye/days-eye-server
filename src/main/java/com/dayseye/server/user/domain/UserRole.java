package com.dayseye.server.user.domain;

/**
 * users.role. 승인 전에는 null.
 * 1차는 기관 담당자 한 명이 입력·검수·최종 승인을 모두 맡는다 (2026-11-24, 관장 역할을 합침). 사람별 업무 배정은 이후 과제
 */
public enum UserRole {
    /** 제작 담당자(기관 담당자): 촬영부터 최종 승인·내보내기까지, 자기 프로젝트만 */
    PRODUCER,
    /** 관리자(데이즈아이 운영자): 가입 승인, 작업 모니터링·재처리, 전체 프로젝트 조회 */
    ADMIN
}
