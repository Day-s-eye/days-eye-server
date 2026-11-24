package com.dayseye.server.review.controller;

import com.dayseye.server.common.security.AuthUser;
import com.dayseye.server.review.dto.ReviewRequest;
import com.dayseye.server.review.dto.ReviewResponse;
import com.dayseye.server.review.dto.TextCorrectionRequest;
import com.dayseye.server.review.dto.TextCorrectionResponse;
import com.dayseye.server.review.dto.TextVersionList;
import com.dayseye.server.review.service.ReviewService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** 검수 API (O/X 판정, 텍스트 정정, 텍스트 이력). 역할은 @PreAuthorize, 주인 확인은 서비스 */
@Tag(name = "검수")
@RestController
@RequestMapping("/api/v1/pages/{pageId}")
@RequiredArgsConstructor
public class ReviewController {

    private final ReviewService reviewService;

    @Operation(summary = "O/X 판정")
    @PreAuthorize("hasRole('PRODUCER')")
    @PostMapping("/review")
    public ReviewResponse reviewPage(@AuthenticationPrincipal AuthUser user, @PathVariable long pageId,
                                     @Valid @RequestBody ReviewRequest request) {
        return reviewService.review(user, pageId, request.result());
    }

    @Operation(summary = "텍스트 정정 (새 버전 저장)")
    @PreAuthorize("hasRole('PRODUCER')")
    @PostMapping("/texts")
    @ResponseStatus(HttpStatus.CREATED)
    public TextCorrectionResponse correctPageText(@AuthenticationPrincipal AuthUser user, @PathVariable long pageId,
                                                  @Valid @RequestBody TextCorrectionRequest request) {
        return reviewService.correct(user, pageId, request.baseVersion(), request.content());
    }

    @Operation(summary = "텍스트 버전 이력")
    @PreAuthorize("hasAnyRole('PRODUCER', 'FINAL_REVIEWER', 'ADMIN')")
    @GetMapping("/texts")
    public TextVersionList listPageTexts(@AuthenticationPrincipal AuthUser user, @PathVariable long pageId,
                                         @Parameter(description = "true면 재촬영 전 사진의 텍스트까지")
                                         @RequestParam(defaultValue = "false") boolean allImages) {
        return reviewService.texts(user, pageId, allImages);
    }
}
