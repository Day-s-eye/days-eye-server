package com.dayseye.server.book.dto;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * PATCH /books/{bookId}의 요청 모양 (Swagger 문서용).
 * 실제 요청은 "안 보낸 필드"와 "null을 보낸 필드"를 구분해야 해서 JSON 그대로 받아 BookUpdate.parse로 검사한다.
 */
@Schema(description = "보낸 필드만 변경. title은 null 불가. 정의되지 않은 필드(status 등)를 보내면 400", minProperties = 1)
public record BookUpdateRequest(
        @Schema(minLength = 1, maxLength = 255) String title,
        @Schema(maxLength = 255, nullable = true) String author,
        @Schema(maxLength = 255, nullable = true) String publisher,
        @Schema(maxLength = 20, nullable = true, pattern = BookRules.ISBN) String isbn,
        @Schema(minimum = "1000", maximum = "2100", nullable = true) Integer publishYear) {
}
