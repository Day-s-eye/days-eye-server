package com.dayseye.server.project.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** POST /projects. 상태는 받지 않는다 (CAPTURING으로 시작) */
public record ProjectCreateRequest(
        @NotBlank(message = "필수 입력입니다")
        @Size(max = 100, message = "1~100자")
        String name,

        @NotBlank(message = "필수 입력입니다")
        @Size(max = 255, message = "1~255자")
        String bookTitle,

        @Size(max = 255, message = "255자 이하")
        String author,

        @Size(max = 255, message = "255자 이하")
        String publisher,

        @Pattern(regexp = ProjectRules.ISBN, message = ProjectRules.ISBN_REASON)
        String isbn) {
}
