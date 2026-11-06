package com.dayseye.server.common.config;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Swagger(/api/swagger-ui.html) 설정. 오른쪽 위 Authorize 버튼에 액세스 토큰을 넣으면 인증이 필요한 API를 호출할 수 있다.
 * 명세의 원본은 docs/api/openapi.yaml이고, 여기서 만들어지는 /api/v3/api-docs는 구현과 명세를 비교하는 데 쓴다.
 */
@Configuration(proxyBeanMethods = false)
public class OpenApiConfig {

    private static final String BEARER = "bearerAuth";

    @Bean
    OpenAPI openApi() {
        return new OpenAPI()
                .info(new Info().title("Days eye API").version("0.1.0")
                        .description("시각장애인용 DAISY 도서 제작 서비스 API (명세 원본: docs/api/openapi.yaml)"))
                .components(new Components().addSecuritySchemes(BEARER,
                        new SecurityScheme().type(SecurityScheme.Type.HTTP).scheme("bearer").bearerFormat("JWT")))
                .addSecurityItem(new SecurityRequirement().addList(BEARER));
    }
}
