package com.dayseye.server.project.dto;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * PATCH /projects/{projectId}의 요청 모양 (Swagger 문서용).
 * 실제 요청은 "안 보낸 필드"와 "null을 보낸 필드"를 구분해야 해서 JSON 그대로 받아 ProjectUpdate.parse로 검사한다.
 */
@Schema(description = "보낸 필드만 변경. name, bookTitle은 null 불가. 정의되지 않은 필드(status 등)를 보내면 400", minProperties = 1)
public record ProjectUpdateRequest(
        @Schema(minLength = 1, maxLength = 100) String name,
        @Schema(minLength = 1, maxLength = 255) String bookTitle,
        @Schema(maxLength = 255, nullable = true) String author,
        @Schema(maxLength = 255, nullable = true) String publisher,
        @Schema(maxLength = 20, nullable = true, pattern = ProjectRules.ISBN) String isbn) {
}
