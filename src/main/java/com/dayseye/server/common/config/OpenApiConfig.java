package com.dayseye.server.common.config;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import io.swagger.v3.oas.models.servers.Server;
import java.util.List;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Swagger(/api/swagger-ui.html) 설정. 오른쪽 위 Authorize 버튼에 액세스 토큰을 넣으면 인증이 필요한 API를 호출할 수 있다.
 * 명세의 원본은 docs/api/openapi.yaml이고, 여기서 만들어지는 /api/v3/api-docs는 구현과 명세를 비교하는 데 쓴다.
 * 서버 주소는 "/" (지금 연 페이지 주소 기준): 운영에서 CloudFront 뒤의 서버는 자기 주소를 EC2 주소로 알기 때문에,
 * 주소를 정해 두면 Swagger의 Try it out이 CloudFront가 아닌 EC2로 요청을 보내 실패한다.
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
                .servers(List.of(new Server().url("/").description("지금 연 주소 (로컬·운영 공통)")))
                .addSecurityItem(new SecurityRequirement().addList(BEARER));
    }
}
