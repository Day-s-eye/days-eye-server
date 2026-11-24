package com.dayseye.server.production.dto;

import com.dayseye.server.project.domain.ProjectStatus;
import com.dayseye.server.project.dto.ProjectJob;

/** 책 단위 작업을 등록했다는 응답 (202) */
public record JobAccepted(ProjectStatus projectStatus, ProjectJob job) {
}
