package com.dayseye.server.common.health;

import com.dayseye.server.common.error.BusinessException;
import com.dayseye.server.common.error.ErrorCode;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** GET /api/v1/health (인증 없음). DB 연결이 안 되면 503 SERVICE_UNAVAILABLE */
@Tag(name = "공통")
@SecurityRequirements
@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class HealthController {

    private final HealthService healthService;

    /** 메서드 이름이 Swagger의 operationId가 된다 (명세와 같은 이름) */
    @Operation(summary = "서버 상태 확인")
    @GetMapping("/health")
    public HealthResponse healthCheck() {
        if (!healthService.isDatabaseUp()) {
            throw new BusinessException(ErrorCode.SERVICE_UNAVAILABLE);
        }
        return healthService.up();
    }
}
