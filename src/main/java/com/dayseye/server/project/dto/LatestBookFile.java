package com.dayseye.server.project.dto;

import com.dayseye.server.production.domain.FileFormat;
import java.time.OffsetDateTime;

/** 최신 완성 파일 (없으면 상세 응답에서 null) */
public record LatestBookFile(int version, FileFormat format, OffsetDateTime createdAt) {
}
