package com.dayseye.server.production.dto;

import com.dayseye.server.production.domain.MetadataSource;
import java.time.OffsetDateTime;

/** 409 VERSION_CONFLICT의 latest (메타데이터) */
public record MetadataLatest(int version, MetadataSource source, OffsetDateTime createdAt) {
}
