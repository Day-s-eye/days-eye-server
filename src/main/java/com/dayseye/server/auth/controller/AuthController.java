package com.dayseye.server.auth.controller;

import com.dayseye.server.auth.dto.EmailCodeRequest;
import com.dayseye.server.auth.dto.EmailCodeResponse;
import com.dayseye.server.auth.dto.FindLoginIdResponse;
import com.dayseye.server.auth.dto.LoginRequest;
import com.dayseye.server.auth.dto.RefreshTokenRequest;
import com.dayseye.server.auth.dto.ResetPasswordRequest;
import com.dayseye.server.auth.dto.SignupRequest;
import com.dayseye.server.auth.dto.TokenResponse;
import com.dayseye.server.auth.dto.VerifyCodeRequest;
import com.dayseye.server.auth.service.AccountRecoveryService;
import com.dayseye.server.auth.service.AuthService;
import com.dayseye.server.common.ratelimit.RateLimited;
import com.dayseye.server.user.dto.MeResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * 인증 API (/api/v1/auth/*). 모두 로그인 없이 부르는 API라 Authorization 헤더를 보지 않는다 (명세 security: []).
 * 소셜 로그인(/auth/social/{provider}, /auth/signup/social)은 1차 구현에서 보류.
 */
@Tag(name = "인증")
@SecurityRequirements
@RestController
@RequestMapping("/api/v1/auth")
@RequiredArgsConstructor
public class AuthController {

    private final AuthService authService;
    private final AccountRecoveryService accountRecoveryService;

    @Operation(summary = "아이디 회원가입")
    @RateLimited("signup")
    @PostMapping("/signup")
    @ResponseStatus(HttpStatus.CREATED)
    public MeResponse signup(@Valid @RequestBody SignupRequest request) {
        return authService.signup(request);
    }

    @Operation(summary = "아이디 로그인")
    @RateLimited("login")
    @PostMapping("/login")
    public TokenResponse login(@Valid @RequestBody LoginRequest request) {
        return authService.login(request);
    }

    @Operation(summary = "토큰 재발급")
    @PostMapping("/refresh")
    public TokenResponse refreshToken(@Valid @RequestBody RefreshTokenRequest request) {
        return authService.refresh(request.refreshToken());
    }

    @Operation(summary = "로그아웃")
    @PostMapping("/logout")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void logout(@Valid @RequestBody RefreshTokenRequest request) {
        authService.logout(request.refreshToken());
    }

    @Operation(summary = "계정 복구 인증 코드 발송")
    @RateLimited("email-codes")
    @PostMapping("/email-codes")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public EmailCodeResponse sendEmailCode(@Valid @RequestBody EmailCodeRequest request) {
        return accountRecoveryService.sendEmailCode(request);
    }

    @Operation(summary = "아이디 찾기")
    @RateLimited("find-id")
    @PostMapping("/find-id")
    public FindLoginIdResponse findLoginId(@Valid @RequestBody VerifyCodeRequest request) {
        return accountRecoveryService.findLoginId(request);
    }

    @Operation(summary = "비밀번호 재설정")
    @RateLimited("reset-password")
    @PostMapping("/reset-password")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void resetPassword(@Valid @RequestBody ResetPasswordRequest request) {
        accountRecoveryService.resetPassword(request);
    }
}
