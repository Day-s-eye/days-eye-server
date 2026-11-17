package com.dayseye.server.project.dto;

import java.util.List;

/** 프로젝트 목록 한 페이지 (목록이 없으면 items: []) */
public record ProjectPage(List<ProjectSummary> items, int page, int size, long totalCount) {
}
