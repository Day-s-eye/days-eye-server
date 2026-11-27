package com.dayseye.server.user.dto;

import com.dayseye.server.common.json.RejectUnknownFields;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** DELETE /users/me: 본인 확인용 지금 비밀번호. 정의되지 않은 필드는 400 (명세 additionalProperties: false) */
@RejectUnknownFields
public record WithdrawRequest(
        @NotNull(message = "필수 항목입니다")
        @Size(max = 64, message = "64자 이하")
        String password) {
}
