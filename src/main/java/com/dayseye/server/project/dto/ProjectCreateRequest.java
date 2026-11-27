package com.dayseye.server.project.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** POST /projects. 책은 책 추가 API로 넣는다 */
public record ProjectCreateRequest(
        @NotBlank(message = "필수 입력입니다")
        @Size(max = 100, message = "1~100자")
        String name) {
}
