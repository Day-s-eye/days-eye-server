package com.dayseye.server.project.controller;

import com.dayseye.server.common.security.AuthUser;
import com.dayseye.server.common.storage.ImageFile;
import com.dayseye.server.project.domain.ProjectStatus;
import com.dayseye.server.project.dto.CoverResponse;
import com.dayseye.server.project.dto.ProjectCreateRequest;
import com.dayseye.server.project.dto.ProjectDetail;
import com.dayseye.server.project.dto.ProjectPage;
import com.dayseye.server.project.dto.ProjectUpdate;
import com.dayseye.server.project.dto.ProjectUpdateRequest;
import com.dayseye.server.project.service.ProjectService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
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
import tools.jackson.databind.JsonNode;

/** 프로젝트 API (/api/v1/projects). 역할은 @PreAuthorize, 주인 확인은 ProjectService */
@Tag(name = "프로젝트")
@RestController
@RequestMapping("/api/v1/projects")
@RequiredArgsConstructor
public class ProjectController {

    private final ProjectService projectService;

    @Operation(summary = "프로젝트 목록")
    @PreAuthorize("hasAnyRole('PRODUCER', 'FINAL_REVIEWER', 'ADMIN')")
    @GetMapping
    public ProjectPage listProjects(
            @AuthenticationPrincipal AuthUser user,
            @Parameter(description = "검색어. 프로젝트명, 도서명, 저자에서 부분 일치")
            @RequestParam(required = false) @Size(max = 100, message = "100자 이하") String q,
            @RequestParam(required = false) ProjectStatus status,
            @Parameter(schema = @Schema(allowableValues = {"updatedAt", "createdAt", "name", "bookTitle"}, defaultValue = "updatedAt"))
            @RequestParam(defaultValue = "updatedAt")
            @Pattern(regexp = "updatedAt|createdAt|name|bookTitle", message = "updatedAt, createdAt, name, bookTitle 중 하나") String sort,
            @Parameter(schema = @Schema(allowableValues = {"desc", "asc"}, defaultValue = "desc"))
            @RequestParam(defaultValue = "desc") @Pattern(regexp = "desc|asc", message = "desc, asc 중 하나") String order,
            @RequestParam(defaultValue = "0") @Min(value = 0, message = "0 이상") int page,
            @RequestParam(defaultValue = "20") @Min(value = 1, message = "1~100") @Max(value = 100, message = "1~100") int size) {
        return projectService.list(user, new ProjectService.ProjectSearch(q, status, sort, order, page, size));
    }

    @Operation(summary = "프로젝트 생성")
    @PreAuthorize("hasRole('PRODUCER')")
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ProjectDetail createProject(@AuthenticationPrincipal AuthUser user, @Valid @RequestBody ProjectCreateRequest request) {
        return projectService.create(user, request);
    }

    @Operation(summary = "프로젝트 상세")
    @PreAuthorize("hasAnyRole('PRODUCER', 'FINAL_REVIEWER', 'ADMIN')")
    @GetMapping("/{projectId}")
    public ProjectDetail getProject(@AuthenticationPrincipal AuthUser user, @PathVariable long projectId) {
        return projectService.get(user, projectId);
    }

    /** "안 보냄"과 "null(지움)"을 구분해야 해서 JSON 그대로 받아 ProjectUpdate.parse로 검사한다 */
    @Operation(summary = "도서 정보 수정")
    @PreAuthorize("hasRole('PRODUCER')")
    @PatchMapping("/{projectId}")
    public ProjectDetail updateProject(
            @AuthenticationPrincipal AuthUser user,
            @PathVariable long projectId,
            @io.swagger.v3.oas.annotations.parameters.RequestBody(required = true, content = @Content(
                    mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = ProjectUpdateRequest.class)))
            @RequestBody JsonNode body) {
        return projectService.update(user, projectId, ProjectUpdate.parse(body));
    }

    @Operation(summary = "프로젝트 삭제")
    @PreAuthorize("hasAnyRole('PRODUCER', 'ADMIN')")
    @DeleteMapping("/{projectId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteProject(@AuthenticationPrincipal AuthUser user, @PathVariable long projectId) {
        projectService.delete(user, projectId);
    }

    @Operation(summary = "표지 이미지 업로드")
    @PreAuthorize("hasRole('PRODUCER')")
    @PutMapping(value = "/{projectId}/cover", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public CoverResponse uploadProjectCover(
            @AuthenticationPrincipal AuthUser user,
            @PathVariable long projectId,
            @Parameter(description = "jpg 또는 png, 10MB 이하") @RequestPart("image") MultipartFile image) {
        return projectService.uploadCover(user, projectId, ImageFile.from(image));
    }
}
