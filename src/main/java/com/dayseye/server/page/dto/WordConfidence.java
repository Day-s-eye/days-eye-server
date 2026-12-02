package com.dayseye.server.page.dto;

/**
 * latestText 안의 낱말 하나와 OCR 신뢰도 (openapi WordConfidence). 위치는 UTF-16 기준, start 포함·end 제외.
 */
public record WordConfidence(int start, int end, double confidence) {
}
