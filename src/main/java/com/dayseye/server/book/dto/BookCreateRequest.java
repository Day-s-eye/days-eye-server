package com.dayseye.server.book.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** POST /projects/{projectId}/books. 상태는 받지 않는다 (CAPTURING으로 시작) */
public record BookCreateRequest(
        @NotBlank(message = "필수 입력입니다")
        @Size(max = 255, message = "1~255자")
        String title,

        @Size(max = 255, message = "255자 이하")
        String author,

        @Size(max = 255, message = "255자 이하")
        String publisher,

        @Pattern(regexp = BookRules.ISBN, message = BookRules.ISBN_REASON)
        String isbn,

        @Min(value = BookRules.YEAR_MIN, message = BookRules.YEAR_REASON)
        @Max(value = BookRules.YEAR_MAX, message = BookRules.YEAR_REASON)
        Integer publishYear) {
}
