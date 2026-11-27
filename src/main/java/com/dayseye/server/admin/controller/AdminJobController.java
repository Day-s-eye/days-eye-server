package com.dayseye.server.admin.controller;

import com.dayseye.server.admin.dto.AdminJob;
import com.dayseye.server.admin.dto.AdminJobPage;
import com.dayseye.server.admin.dto.AdminStats;
import com.dayseye.server.admin.service.AdminJobService;
import com.dayseye.server.common.security.AuthUser;
import com.dayseye.server.job.domain.JobStatus;
import com.dayseye.server.job.domain.JobType;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** 관리자: 작업 모니터링·재처리, 전체 현황 (/api/v1/admin). 관리자만 */
@Tag(name = "관리자")
@PreAuthorize("hasRole('ADMIN')")
@RestController
@RequestMapping("/api/v1/admin")
@RequiredArgsConstructor
public class AdminJobController {

    private final AdminJobService adminJobService;

    @Operation(summary = "작업 목록 (실패 거르기, 시도 이력)")
    @GetMapping("/jobs")
    public AdminJobPage listJobs(
            @RequestParam(required = false) JobStatus status,
            @RequestParam(required = false) JobType type,
            @RequestParam(required = false) Long projectId,
            @RequestParam(required = false) Long bookId,
            @RequestParam(defaultValue = "0") @Min(value = 0, message = "0 이상") int page,
            @RequestParam(defaultValue = "20") @Min(value = 1, message = "1~100") @Max(value = 100, message = "1~100") int size) {
        return adminJobService.list(status, type, projectId, bookId, page, size);
    }

    @Operation(summary = "실패 작업 재처리")
    @PostMapping("/jobs/{jobId}/retry")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public AdminJob retryJob(@AuthenticationPrincipal AuthUser admin, @PathVariable long jobId) {
        return adminJobService.retry(admin.userId(), jobId);
    }

    @Operation(summary = "전체 현황")
    @GetMapping("/stats")
    public AdminStats getAdminStats() {
        return adminJobService.stats();
    }
}
