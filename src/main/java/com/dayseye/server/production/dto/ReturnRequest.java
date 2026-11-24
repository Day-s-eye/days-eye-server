package com.dayseye.server.production.dto;

import com.dayseye.server.common.json.RejectUnknownFields;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** POST /projects/{projectId}/return. reason은 제작 담당자에게 메일로 전달하고 DB에는 저장하지 않는다 */
@RejectUnknownFields
public record ReturnRequest(@NotBlank(message = "필수 입력입니다") @Size(max = 500, message = "1~500자") String reason) {
}
