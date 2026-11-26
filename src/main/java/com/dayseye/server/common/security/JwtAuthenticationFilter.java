package com.dayseye.server.common.security;

import com.dayseye.server.common.error.ErrorCode;
import com.dayseye.server.user.domain.User;
import com.dayseye.server.user.repository.UserRepository;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.List;
import java.util.Optional;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Authorization: Bearer 액세스토큰 → 사용자를 DB에서 읽어 로그인 상태로 만든다.
 * - 토큰이 없으면 그대로 통과 → 인증이 필요한 경로면 RestAuthenticationEntryPoint가 401 UNAUTHORIZED
 * - 만료·위조면 사유를 요청에 적어 두고 통과 → 401 TOKEN_EXPIRED / TOKEN_INVALID
 * - 탈퇴한 사용자면 401 UNAUTHORIZED
 * - 공개 경로(PublicEndpoints)는 헤더를 보지 않는다
 * 역할 권한(ROLE_PRODUCER 등)은 승인된 사용자에게만 준다.
 */
public class JwtAuthenticationFilter extends OncePerRequestFilter {

    /** 401 응답의 code를 고르기 위해 요청에 남기는 값 */
    public static final String AUTH_ERROR_ATTRIBUTE = JwtAuthenticationFilter.class.getName() + ".error";

    private static final String BEARER_PREFIX = "Bearer ";

    private final JwtProvider jwtProvider;
    private final UserRepository userRepository;

    public JwtAuthenticationFilter(JwtProvider jwtProvider, UserRepository userRepository) {
        this.jwtProvider = jwtProvider;
        this.userRepository = userRepository;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return PublicEndpoints.matches(request);
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String header = request.getHeader("Authorization");
        if (header != null && header.startsWith(BEARER_PREFIX)) {
            authenticate(header.substring(BEARER_PREFIX.length()).trim(), request);
        }
        chain.doFilter(request, response);
    }

    private void authenticate(String token, HttpServletRequest request) {
        long userId;
        try {
            userId = jwtProvider.parseAccessToken(token);
        } catch (JwtProvider.InvalidTokenException e) {
            request.setAttribute(AUTH_ERROR_ATTRIBUTE, e.errorCode());
            return;
        }
        Optional<User> user = userRepository.findById(userId);
        if (user.isEmpty()) {
            request.setAttribute(AUTH_ERROR_ATTRIBUTE, ErrorCode.TOKEN_INVALID);
            return;
        }
        if (user.get().isWithdrawn()) {
            // 탈퇴한 사람의 남은 액세스 토큰 (최대 30분): 로그인하지 않은 것으로
            request.setAttribute(AUTH_ERROR_ATTRIBUTE, ErrorCode.UNAUTHORIZED);
            return;
        }
        AuthUser authUser = new AuthUser(userId, user.get().getApprovalStatus(), user.get().getRole());
        List<SimpleGrantedAuthority> authorities = authUser.isApproved() && authUser.role() != null
                ? List.of(new SimpleGrantedAuthority("ROLE_" + authUser.role().name()))
                : List.of();
        SecurityContextHolder.getContext()
                .setAuthentication(UsernamePasswordAuthenticationToken.authenticated(authUser, null, authorities));
    }
}
