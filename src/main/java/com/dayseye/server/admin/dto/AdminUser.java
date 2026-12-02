package com.dayseye.server.admin.dto;

import com.dayseye.server.auth.domain.SocialProvider;
import com.dayseye.server.user.domain.ApprovalStatus;
import com.dayseye.server.user.domain.UserRole;
import com.dayseye.server.user.dto.UserRef;
import java.time.OffsetDateTime;
import java.util.List;

/**
 * 관리자 화면의 사용자 한 명 (가입 승인 목록, 승인·반려 응답).
 *
 * @param processedBy 마지막으로 승인·반려·승인 해제한 관리자 (처음 가입해 처리 전이면 null)
 */
public record AdminUser(
        long id,
        String name,
        String email,
        String org,
        ApprovalStatus approvalStatus,
        UserRole role,
        String loginId,
        List<SocialProvider> socialProviders,
        UserRef processedBy,
        OffsetDateTime processedAt,
        String rejectReason,
        OffsetDateTime createdAt) {
}
