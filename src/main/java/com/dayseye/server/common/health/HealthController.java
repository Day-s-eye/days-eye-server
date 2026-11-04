package com.dayseye.server.common.health;

import com.dayseye.server.common.error.ErrorCode;
import com.dayseye.server.common.error.ErrorResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** GET /api/v1/health (인증 없음). DB 연결이 안 되면 503 SERVICE_UNAVAILABLE */
@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class HealthController {

    private final HealthService healthService;

    @GetMapping("/health")
    public ResponseEntity<?> health() {
        if (healthService.isDatabaseUp()) {
            return ResponseEntity.ok(healthService.up());
        }
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                .body(ErrorResponse.of(ErrorCode.SERVICE_UNAVAILABLE));
    }
}
