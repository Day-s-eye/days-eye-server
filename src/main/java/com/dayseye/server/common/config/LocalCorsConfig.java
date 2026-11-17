package com.dayseye.server.common.config;

import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

/**
 * 로컬 전용 CORS: 웹 팀이 자기 PC의 React 개발 서버(예: http://localhost:5173)에서 로컬 서버(8080)를 부를 수 있게 한다.
 * 운영(prod)은 CloudFront로 웹과 API가 같은 주소라 CORS를 열지 않는다 (이 설정이 없으면 SecurityConfig도 CORS를 켜지 않음).
 * 허용 주소는 app.cors.allowed-origins (application-local.yml, 쉼표로 여러 개).
 */
@Configuration(proxyBeanMethods = false)
@Profile("local")
public class LocalCorsConfig {

    /** 이름을 정해 둔다: Spring MVC 내부에도 CorsConfigurationSource 빈이 있어 타입만으로는 구분되지 않는다 */
    public static final String BEAN_NAME = "localCorsConfigurationSource";

    @Bean(BEAN_NAME)
    CorsConfigurationSource localCorsConfigurationSource(@Value("${app.cors.allowed-origins}") List<String> allowedOrigins) {
        CorsConfiguration config = new CorsConfiguration();
        config.setAllowedOrigins(allowedOrigins);
        config.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
        config.setAllowedHeaders(List.of("Authorization", "Content-Type", "X-Request-Id"));
        config.setExposedHeaders(List.of("X-Request-Id"));
        config.setAllowCredentials(false);
        config.setMaxAge(3600L);
        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/api/**", config);
        return source;
    }
}
