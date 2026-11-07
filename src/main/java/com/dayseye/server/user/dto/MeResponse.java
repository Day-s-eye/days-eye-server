package com.dayseye.server.user.dto;

import com.dayseye.server.auth.domain.SocialProvider;
import com.dayseye.server.common.util.UtcTime;
import com.dayseye.server.user.domain.ApprovalStatus;
import com.dayseye.server.user.domain.User;
import com.dayseye.server.user.domain.UserRole;
import java.time.OffsetDateTime;
import java.util.List;

/**
 * 내 정보 (GET /users/me, 가입 응답, 로그인·재발급 응답의 user). 값이 없는 필드도 null로 내보낸다.
 *
 * @param loginId         아이디 가입자만 (소셜 전용 가입자는 null)
 * @param socialProviders 연결된 소셜 계정 (없으면 [])
 */
public record MeResponse(
        long id,
        String name,
        String email,
        String org,
        ApprovalStatus approvalStatus,
        UserRole role,
        String loginId,
        List<SocialProvider> socialProviders,
        OffsetDateTime lastLoginAt,
        OffsetDateTime createdAt) {

    public static MeResponse of(User user, String loginId, List<SocialProvider> socialProviders) {
        return new MeResponse(
                user.getId(),
                user.getName(),
                user.getEmail(),
                user.getOrg(),
                user.getApprovalStatus(),
                user.getRole(),
                loginId,
                socialProviders.stream().sorted().toList(),
                UtcTime.toSeoul(user.getLastLoginAt()),
                UtcTime.toSeoul(user.getCreatedAt()));
    }
}
