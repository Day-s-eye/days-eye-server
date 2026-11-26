package com.dayseye.server.book.dto;

/** @param coverUrl 새 표지 presigned URL (5분 유효) */
public record CoverResponse(String coverUrl) {
}
