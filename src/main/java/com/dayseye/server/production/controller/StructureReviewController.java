package com.dayseye.server.production.controller;

import com.dayseye.server.common.security.AuthUser;
import com.dayseye.server.production.dto.StructureReview;
import com.dayseye.server.production.dto.StructureReviewList;
import com.dayseye.server.production.dto.StructureReviewRequest;
import com.dayseye.server.production.service.StructureReviewService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 쪽별 구조 확인 (구조 검수). 확인은 주인만, 조회는 주인·관리자 */
@Tag(name = "제작")
@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class StructureReviewController {

    private final StructureReviewService structureReviewService;

    @Operation(summary = "쪽 구조 확인·확인 해제")
    @PreAuthorize("hasRole('PRODUCER')")
    @PostMapping("/pages/{pageId}/structure-review")
    public StructureReview reviewPageStructure(@AuthenticationPrincipal AuthUser user, @PathVariable long pageId,
                                               @Valid @RequestBody StructureReviewRequest request) {
        return structureReviewService.review(user, pageId, request.checked(), request.metadataVersion());
    }

    @Operation(summary = "책 전체 쪽의 구조 확인 조회")
    @PreAuthorize("hasAnyRole('PRODUCER', 'ADMIN')")
    @GetMapping("/books/{bookId}/structure-reviews")
    public StructureReviewList listStructureReviews(@AuthenticationPrincipal AuthUser user, @PathVariable long bookId) {
        return structureReviewService.list(user, bookId);
    }
}
