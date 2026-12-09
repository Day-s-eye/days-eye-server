package com.dayseye.server.production.controller;

import com.dayseye.server.common.security.AuthUser;
import com.dayseye.server.production.dto.ApproveBookRequest;
import com.dayseye.server.production.dto.ExportResponse;
import com.dayseye.server.production.dto.JobAccepted;
import com.dayseye.server.production.dto.MetadataResponse;
import com.dayseye.server.production.dto.MetadataUpdateRequest;
import com.dayseye.server.production.dto.ReopenBookRequest;
import com.dayseye.server.production.service.MetadataService;
import com.dayseye.server.production.service.ProductionService;
import com.dayseye.server.book.dto.BookDetail;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** 제작 API (검증 완료, 메타데이터, HWP 변환, 최종 승인·되돌리기, 내보내기). 역할은 @PreAuthorize, 주인 확인은 서비스. 단계를 바꾸는 API는 모두 주인만 */
@Tag(name = "제작")
@RestController
@RequestMapping("/api/v1/books/{bookId}")
@RequiredArgsConstructor
public class ProductionController {

    private final ProductionService productionService;
    private final MetadataService metadataService;

    @Operation(summary = "검증 완료 (메타데이터 작업 시작)")
    @PreAuthorize("hasRole('PRODUCER')")
    @PostMapping("/verify-complete")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public JobAccepted completeVerification(@AuthenticationPrincipal AuthUser user, @PathVariable long bookId) {
        return productionService.completeVerification(user, bookId);
    }

    @Operation(summary = "DAISY 구조(메타데이터) 조회")
    @PreAuthorize("hasAnyRole('PRODUCER', 'ADMIN')")
    @GetMapping("/metadata")
    public MetadataResponse getMetadata(@AuthenticationPrincipal AuthUser user, @PathVariable long bookId) {
        return metadataService.get(user, bookId);
    }

    @Operation(summary = "DAISY 구조 수정 (새 버전 저장)")
    @PreAuthorize("hasRole('PRODUCER')")
    @PutMapping("/metadata")
    public MetadataResponse updateMetadata(@AuthenticationPrincipal AuthUser user, @PathVariable long bookId,
                                           @Valid @RequestBody MetadataUpdateRequest request) {
        return metadataService.update(user, bookId, request.baseVersion(), request.document());
    }

    @Operation(summary = "HWP 변환 요청")
    @PreAuthorize("hasRole('PRODUCER')")
    @PostMapping("/build")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public JobAccepted buildBook(@AuthenticationPrincipal AuthUser user, @PathVariable long bookId) {
        return productionService.buildBook(user, bookId);
    }

    @Operation(summary = "최종 승인")
    @PreAuthorize("hasRole('PRODUCER')")
    @PostMapping("/final-approve")
    public BookDetail approveBook(@AuthenticationPrincipal AuthUser user, @PathVariable long bookId,
                                     @Valid @RequestBody ApproveBookRequest request) {
        return productionService.approveBook(user, bookId, request.bookFileVersion());
    }

    @Operation(summary = "검수 화면으로 되돌리기")
    @PreAuthorize("hasRole('PRODUCER')")
    @PostMapping("/return")
    public BookDetail returnToReview(@AuthenticationPrincipal AuthUser user, @PathVariable long bookId) {
        return productionService.returnToReview(user, bookId);
    }

    @Operation(summary = "완료한 책 다시 열기 (구조 검수로)")
    @PreAuthorize("hasRole('PRODUCER')")
    @PostMapping("/reopen")
    public BookDetail reopenBook(@AuthenticationPrincipal AuthUser user, @PathVariable long bookId,
                                 @Valid @RequestBody ReopenBookRequest request) {
        return productionService.reopenBook(user, bookId, request.reason().strip());
    }

    @Operation(summary = "완성 파일 다운로드")
    @PreAuthorize("hasAnyRole('PRODUCER', 'ADMIN')")
    @GetMapping("/export")
    public ExportResponse exportBook(@AuthenticationPrincipal AuthUser user, @PathVariable long bookId) {
        return productionService.exportBook(user, bookId);
    }
}
