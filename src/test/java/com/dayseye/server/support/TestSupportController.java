package com.dayseye.server.support;

import com.dayseye.server.common.error.BusinessException;
import com.dayseye.server.common.error.ErrorCode;
import com.dayseye.server.common.security.AuthUser;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import java.util.Map;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 테스트에서만 존재하는 API (src/test). 실제 API가 생기기 전에 공통 모듈(오류 처리·인증·권한)을 확인하는 데 쓴다.
 */
@RestController
@RequestMapping("/api/v1/test-support")
class TestSupportController {

    @GetMapping("/me")
    AuthUser me(@AuthenticationPrincipal AuthUser user) {
        return user;
    }

    @PreAuthorize("hasRole('PRODUCER')")
    @GetMapping("/producer-only")
    Map<String, String> producerOnly() {
        return Map.of("result", "ok");
    }

    @PostMapping("/validate")
    Map<String, String> validate(@Valid @RequestBody SampleRequest request) {
        return Map.of("name", request.name());
    }

    @GetMapping("/business-error")
    void businessError() {
        throw new BusinessException(ErrorCode.PROJECT_NOT_FOUND);
    }

    @GetMapping("/unexpected-error")
    void unexpectedError() {
        throw new IllegalStateException("테스트용 예상하지 못한 오류");
    }

    record SampleRequest(
            @NotBlank(message = "필수 입력입니다") String name,
            @Email(message = "이메일 형식이 아닙니다") String email) {
    }
}
