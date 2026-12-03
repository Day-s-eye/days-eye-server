package com.dayseye.server.user.controller;

import com.dayseye.server.common.security.AuthUser;
import com.dayseye.server.user.dto.ChangePasswordRequest;
import com.dayseye.server.user.dto.MeResponse;
import com.dayseye.server.user.dto.MeUpdateRequest;
import com.dayseye.server.user.dto.WithdrawRequest;
import com.dayseye.server.user.service.UserService;
import com.dayseye.server.user.service.WithdrawalService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * 로그인한 사용자 본인 (/api/v1/users/me). 이름 수정 외에는 미승인(PENDING)도 부를 수 있다 (승인 게이트가 허용).
 * 반려(REJECTED)는 승인 게이트에서 403 ACCOUNT_REJECTED.
 */
@Tag(name = "사용자")
@RestController
@RequestMapping("/api/v1/users/me")
@RequiredArgsConstructor
public class UserController {

    private final UserService userService;
    private final WithdrawalService withdrawalService;

    @Operation(summary = "내 정보 조회")
    @GetMapping
    public MeResponse getMe(@AuthenticationPrincipal AuthUser user) {
        return userService.getMe(user.userId());
    }

    @Operation(summary = "내 이름 수정")
    @PatchMapping
    public MeResponse updateMe(@AuthenticationPrincipal AuthUser user, @Valid @RequestBody MeUpdateRequest request) {
        return userService.rename(user.userId(), request.name());
    }

    @Operation(summary = "비밀번호 변경")
    @PutMapping("/password")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void changePassword(@AuthenticationPrincipal AuthUser user, @Valid @RequestBody ChangePasswordRequest request) {
        userService.changePassword(user.userId(), request);
    }

    @Operation(summary = "회원 탈퇴")
    @DeleteMapping
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void withdraw(@AuthenticationPrincipal AuthUser user, @Valid @RequestBody WithdrawRequest request) {
        withdrawalService.withdraw(user, request.password(), request.idToken());
    }
}
