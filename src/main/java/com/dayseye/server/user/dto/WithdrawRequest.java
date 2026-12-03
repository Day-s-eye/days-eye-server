package com.dayseye.server.user.dto;

import com.dayseye.server.common.json.RejectUnknownFields;
import jakarta.validation.constraints.Size;

/**
 * DELETE /users/me: 본인 확인. 아이디로 가입한 사람은 지금 비밀번호, 구글·애플로만 가입한 사람은 방금 받은 ID 토큰.
 * 어느 쪽이 필요한지는 서버가 계정을 보고 정한다 (빠지면 400). 정의되지 않은 필드는 400 (명세 additionalProperties: false)
 */
@RejectUnknownFields
public record WithdrawRequest(
        @Size(max = 64, message = "64자 이하")
        String password,

        @Size(max = 8192, message = "8192자 이하")
        String idToken) {
}
