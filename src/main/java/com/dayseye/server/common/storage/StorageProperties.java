package com.dayseye.server.common.storage;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * app.storage.* — 파일 저장소(S3).
 * 로컬은 RustFS(endpoint http://localhost:9000, path-style, 로컬 전용 키), 운영은 AWS S3(endpoint 없음, 키 없이 EC2 IAM Role).
 * presigned URL은 5분 유효 (CLAUDE.md 규칙 11).
 */
@Validated
@ConfigurationProperties("app.storage")
public record StorageProperties(
        @NotBlank String bucket,
        @NotBlank String region,
        String endpoint,
        boolean pathStyle,
        String accessKey,
        String secretKey,
        @NotNull Duration presignTtl) {

    public boolean hasEndpoint() {
        return endpoint != null && !endpoint.isBlank();
    }

    public boolean hasStaticCredentials() {
        return accessKey != null && !accessKey.isBlank();
    }
}
