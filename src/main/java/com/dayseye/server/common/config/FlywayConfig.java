package com.dayseye.server.common.config;

import java.util.Map;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.flyway.autoconfigure.FlywayConfigurationCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Flyway placeholder: V2__seed_admin.sql의 ${adminLoginId} 등에 첫 관리자 값을 넣는다.
 * AdminSeedProperties의 검사를 통과한 값만 들어간다 (형식이 틀리면 마이그레이션 전에 시작 실패).
 */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(AdminSeedProperties.class)
public class FlywayConfig {

    @Bean
    FlywayConfigurationCustomizer adminSeedPlaceholders(AdminSeedProperties admin) {
        return configuration -> configuration.placeholders(Map.of(
                "adminLoginId", admin.loginId(),
                "adminEmail", admin.email(),
                "adminName", admin.name(),
                "adminPasswordHash", admin.passwordHash()));
    }
}
