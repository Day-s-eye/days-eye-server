package com.dayseye.server.common.security;

import com.dayseye.server.user.domain.ApprovalStatus;
import com.dayseye.server.user.domain.UserRole;

/**
 * 로그인한 사용자. 컨트롤러에서 @AuthenticationPrincipal AuthUser user 로 받는다.
 * 매 요청 DB에서 읽은 값이라 승인·반려가 바로 반영된다.
 */
public record AuthUser(long userId, ApprovalStatus approvalStatus, UserRole role) {

    public boolean isApproved() {
        return approvalStatus == ApprovalStatus.APPROVED;
    }

    public boolean hasRole(UserRole expected) {
        return isApproved() && role == expected;
    }
}
