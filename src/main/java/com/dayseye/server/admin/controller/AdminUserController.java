package com.dayseye.server.admin.controller;

import com.dayseye.server.admin.dto.AdminUser;
import com.dayseye.server.admin.dto.AdminUserPage;
import com.dayseye.server.admin.dto.ApproveUserRequest;
import com.dayseye.server.admin.dto.ChangeRoleRequest;
import com.dayseye.server.admin.dto.RejectUserRequest;
import com.dayseye.server.admin.service.AdminUserService;
import com.dayseye.server.common.security.AuthUser;
import com.dayseye.server.user.domain.ApprovalStatus;
import com.dayseye.server.user.domain.UserRole;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 관리자: 가입 승인·역할 변경 (/api/v1/admin/users). 관리자만.
 * 웹에 관리자 화면이 생기기 전에는 Swagger(/api/swagger-ui.html)에서 직접 호출한다.
 */
@Tag(name = "관리자")
@PreAuthorize("hasRole('ADMIN')")
@RestController
@RequestMapping("/api/v1/admin/users")
@RequiredArgsConstructor
public class AdminUserController {

    private final AdminUserService adminUserService;

    @Operation(summary = "사용자 목록 (승인 상태·역할 거르기)")
    @GetMapping
    public AdminUserPage listUsersForApproval(
            @RequestParam(defaultValue = "PENDING") ApprovalStatus approvalStatus,
            @Parameter(description = "역할로 거르기. 관리자 명단은 approvalStatus=APPROVED&role=ADMIN")
            @RequestParam(required = false) UserRole role,
            @Parameter(description = "이름, 이메일, 소속에서 부분 일치")
            @RequestParam(required = false) @Size(max = 100, message = "100자 이하") String q,
            @RequestParam(defaultValue = "0") @Min(value = 0, message = "0 이상") int page,
            @RequestParam(defaultValue = "20") @Min(value = 1, message = "1~100") @Max(value = 100, message = "1~100") int size) {
        return adminUserService.list(approvalStatus, role, q, page, size);
    }

    @Operation(summary = "가입 승인 (역할·소속 지정)")
    @PostMapping("/{userId}/approve")
    public AdminUser approveUser(@AuthenticationPrincipal AuthUser admin, @PathVariable long userId,
                                 @Valid @RequestBody ApproveUserRequest request) {
        return adminUserService.approve(admin.userId(), userId, request);
    }

    @Operation(summary = "가입 반려")
    @PostMapping("/{userId}/reject")
    public AdminUser rejectUser(@AuthenticationPrincipal AuthUser admin, @PathVariable long userId,
                                @Valid @RequestBody RejectUserRequest request) {
        return adminUserService.reject(admin.userId(), userId, request.reason());
    }

    @Operation(summary = "승인 해제 (승인 대기로 되돌림)")
    @PostMapping("/{userId}/revoke")
    public AdminUser revokeUserApproval(@AuthenticationPrincipal AuthUser admin, @PathVariable long userId) {
        return adminUserService.revoke(admin.userId(), userId);
    }

    @Operation(summary = "역할 변경 (관리자 지정·해제)")
    @PutMapping("/{userId}/role")
    public AdminUser changeUserRole(@PathVariable long userId, @Valid @RequestBody ChangeRoleRequest request) {
        return adminUserService.changeRole(userId, request.role());
    }
}
