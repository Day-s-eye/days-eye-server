package com.dayseye.server.user.dto;

import com.dayseye.server.common.json.RejectUnknownFields;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** PATCH /users/me: 바꿀 수 있는 것은 이름뿐이라 name이 필요하다 (null 불가). 정의되지 않은 필드는 400 */
@RejectUnknownFields
@Schema(description = "보낸 필드만 변경. name은 null 불가. 정의되지 않은 필드를 보내면 400", minProperties = 1)
public record MeUpdateRequest(
        @NotBlank(message = "비울 수 없습니다")
        @Size(max = 50, message = "1~50자")
        @Schema(minLength = 1, maxLength = 50)
        String name) {
}
