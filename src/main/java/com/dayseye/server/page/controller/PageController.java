package com.dayseye.server.page.controller;

import com.dayseye.server.common.security.AuthUser;
import com.dayseye.server.common.storage.ImageFile;
import com.dayseye.server.page.domain.CaptureMode;
import com.dayseye.server.page.domain.PageStatus;
import com.dayseye.server.page.dto.PageDetail;
import com.dayseye.server.page.dto.PageList;
import com.dayseye.server.page.dto.PageMoveRequest;
import com.dayseye.server.page.dto.PageSummary;
import com.dayseye.server.page.service.PageService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import java.time.OffsetDateTime;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/** 페이지 API (사진 업로드, 목록, 상세, 재촬영, 사진 삭제·이동). 역할은 @PreAuthorize, 주인 확인은 서비스 */
@Tag(name = "페이지")
@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class PageController {

    private static final String CLIENT_REF = "앱이 사진마다 만든 고유 참조값 (UUID 권장, 선택). 같은 값으로 다시 보내면 저장된 결과를 돌려줌";
    private static final String CLIENT_REF_PATTERN = "^[A-Za-z0-9_-]{8,64}$";
    private static final String CLIENT_REF_REASON = "영문·숫자·-·_ 8~64자";

    private final PageService pageService;

    @Operation(summary = "사진 업로드 (페이지 생성)")
    @PreAuthorize("hasRole('PRODUCER')")
    @ApiResponse(responseCode = "201", description = "업로드 완료 (OCR 대기)",
            content = @Content(schema = @Schema(implementation = PageSummary.class)))
    @ApiResponse(responseCode = "200", description = "같은 clientRef로 이미 저장된 사진 (다시 저장하지 않음)",
            content = @Content(schema = @Schema(implementation = PageSummary.class)))
    @PostMapping(value = "/books/{bookId}/pages", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<PageSummary> uploadPage(
            @AuthenticationPrincipal AuthUser user,
            @PathVariable long bookId,
            @Parameter(description = "촬영 순번. 프로젝트 안에서 중복 불가")
            @RequestParam @Min(value = 1, message = "1 이상이어야 합니다") int seq,
            @Parameter(description = "DOUBLE이면 앱이 2쪽 사진을 잘라 순번을 이어서 두 번 보냄") @RequestParam CaptureMode captureMode,
            @Parameter(description = CLIENT_REF) @RequestParam(required = false)
            @Pattern(regexp = CLIENT_REF_PATTERN, message = CLIENT_REF_REASON) String clientRef,
            @Parameter(description = "jpg 또는 png, 10MB 이하") @RequestPart("image") MultipartFile image) {
        PageService.UploadResult result = pageService.upload(user, bookId, seq, captureMode, clientRef, ImageFile.from(image));
        return ResponseEntity.status(result.created() ? HttpStatus.CREATED : HttpStatus.OK).body(result.page());
    }

    @Operation(summary = "페이지 목록 (사진첩·검수 탐색·재촬영 목록)")
    @PreAuthorize("hasAnyRole('PRODUCER', 'ADMIN')")
    @GetMapping("/books/{bookId}/pages")
    public PageList listPages(
            @AuthenticationPrincipal AuthUser user,
            @PathVariable long bookId,
            @Parameter(description = "여러 개면 반복 (status=PROOF_DONE&status=CORRECTION_PENDING)")
            @RequestParam(required = false) List<PageStatus> status,
            @Parameter(description = "이 시각 이후 바뀐 페이지만 (직전 응답의 serverTime)")
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) OffsetDateTime updatedSince) {
        return pageService.list(user, bookId, status, updatedSince);
    }

    @Operation(summary = "페이지 상세 (원본·OCR·교열·최신 텍스트)")
    @PreAuthorize("hasAnyRole('PRODUCER', 'ADMIN')")
    @GetMapping("/pages/{pageId}")
    public PageDetail getPage(@AuthenticationPrincipal AuthUser user, @PathVariable long pageId) {
        return pageService.get(user, pageId);
    }

    @Operation(summary = "재촬영 (사진 교체)")
    @PreAuthorize("hasRole('PRODUCER')")
    @PutMapping(value = "/pages/{pageId}/image", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public PageSummary replacePageImage(
            @AuthenticationPrincipal AuthUser user,
            @PathVariable long pageId,
            @RequestParam CaptureMode captureMode,
            @Parameter(description = CLIENT_REF) @RequestParam(required = false)
            @Pattern(regexp = CLIENT_REF_PATTERN, message = CLIENT_REF_REASON) String clientRef,
            @Parameter(description = "jpg 또는 png, 10MB 이하") @RequestPart("image") MultipartFile image) {
        return pageService.replaceImage(user, pageId, captureMode, clientRef, ImageFile.from(image));
    }

    @Operation(summary = "사진 삭제 (페이지 삭제)")
    @PreAuthorize("hasRole('PRODUCER')")
    @DeleteMapping("/pages/{pageId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deletePage(@AuthenticationPrincipal AuthUser user, @PathVariable long pageId) {
        pageService.delete(user, pageId);
    }

    @Operation(summary = "사진을 다른 책으로 옮기기")
    @PreAuthorize("hasRole('PRODUCER')")
    @PostMapping("/pages/{pageId}/move")
    public PageSummary movePage(@AuthenticationPrincipal AuthUser user, @PathVariable long pageId,
                                @Valid @RequestBody PageMoveRequest request) {
        return pageService.move(user, pageId, request.targetBookId());
    }
}
