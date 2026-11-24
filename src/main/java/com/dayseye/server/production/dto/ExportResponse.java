package com.dayseye.server.production.dto;

import com.dayseye.server.production.domain.FileFormat;
import java.time.OffsetDateTime;

/** 완성 파일 다운로드 (5분 유효 URL, 파일 이름은 "도서명.hwpx") */
public record ExportResponse(String downloadUrl, OffsetDateTime expiresAt, String fileName, FileFormat format, int version) {
}
