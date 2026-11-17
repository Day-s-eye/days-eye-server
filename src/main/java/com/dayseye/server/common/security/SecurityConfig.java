package com.dayseye.server.common.security;

import com.dayseye.server.common.config.LocalCorsConfig;
import com.dayseye.server.common.error.ErrorResponseWriter;
import com.dayseye.server.user.repository.UserRepository;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.web.cors.CorsConfigurationSource;

/**
 * 보안 설정.
 * 요청 → JwtAuthenticationFilter(토큰 → 사용자) → ApprovalGateFilter(미승인·반려 차단) → 경로별 인가 → 컨트롤러
 * - 공개 경로(PublicEndpoints) 외에는 로그인 필요. 실패는 401/403 JSON (EntryPoint, AccessDeniedHandler)
 * - 역할 검사는 컨트롤러 메서드의 @PreAuthorize("hasRole('PRODUCER')") 등으로 한다
 * - 세션을 만들지 않는다 (매 요청 토큰). Cache-Control: no-store는 Spring Security 기본 헤더로 붙는다
 */
@Configuration(proxyBeanMethods = false)
@EnableMethodSecurity
@EnableConfigurationProperties({JwtProperties.class, CloudFrontProperties.class})
public class SecurityConfig {

    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http,
                                            JwtProvider jwtProvider,
                                            UserRepository userRepository,
                                            ErrorResponseWriter errorResponseWriter,
                                            RestAuthenticationEntryPoint authenticationEntryPoint,
                                            RestAccessDeniedHandler accessDeniedHandler,
                                            @Qualifier(LocalCorsConfig.BEAN_NAME)
                                            ObjectProvider<CorsConfigurationSource> corsConfigurationSource) throws Exception {
        JwtAuthenticationFilter jwtFilter = new JwtAuthenticationFilter(jwtProvider, userRepository);
        ApprovalGateFilter approvalGate = new ApprovalGateFilter(errorResponseWriter);

        http
                .csrf(AbstractHttpConfigurer::disable)
                .httpBasic(AbstractHttpConfigurer::disable)
                .formLogin(AbstractHttpConfigurer::disable)
                .logout(AbstractHttpConfigurer::disable)
                .requestCache(AbstractHttpConfigurer::disable)
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers(PublicEndpoints.PATTERNS).permitAll()
                        .anyRequest().authenticated())
                .exceptionHandling(handling -> handling
                        .authenticationEntryPoint(authenticationEntryPoint)
                        .accessDeniedHandler(accessDeniedHandler))
                .addFilterBefore(jwtFilter, UsernamePasswordAuthenticationFilter.class)
                .addFilterAfter(approvalGate, JwtAuthenticationFilter.class);
        // 로컬 프로필에만 CORS 설정이 있다 (LocalCorsConfig). 브라우저의 사전 요청(OPTIONS)이 로그인 검사에 막히지 않도록 보안 필터에서 처리
        CorsConfigurationSource cors = corsConfigurationSource.getIfAvailable();
        if (cors != null) {
            http.cors(c -> c.configurationSource(cors));
        }
        return http.build();
    }

    /** 비밀번호 해시는 BCrypt (비용 10, 첫 관리자 해시와 같은 값). $2a$·$2b$·$2y$ 해시를 모두 확인할 수 있다 */
    @Bean
    PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    /**
     * Spring Boot가 임시 비밀번호를 만들어 로그에 찍는 기본 사용자 설정을 끈다 (비밀번호 원문 로그 금지).
     * 로그인은 JWT로만 한다.
     */
    @Bean
    UserDetailsService noDefaultUser() {
        return username -> {
            throw new UsernameNotFoundException("아이디·비밀번호 로그인은 /api/v1/auth/login을 사용합니다");
        };
    }
}
