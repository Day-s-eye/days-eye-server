package com.dayseye.server.review.dto;

import com.dayseye.server.page.dto.TextVersion;
import java.util.List;

/** 텍스트 버전 이력 (최신 버전부터) */
public record TextVersionList(List<TextVersion> items) {
}
