package com.dayseye.server.common.security;

import static org.assertj.core.api.Assertions.assertThat;

import com.dayseye.server.common.error.ErrorCode;
import com.dayseye.server.user.domain.ApprovalStatus;
import org.junit.jupiter.api.Test;

/** 승인 게이트 규칙 (명세 공통 규칙 4) */
class ApprovalGateFilterTest {

    @Test
    void 승인된_사용자는_어디든_통과한다() {
        assertThat(ApprovalGateFilter.check(ApprovalStatus.APPROVED, "GET", "/api/v1/projects")).isNull();
    }

    @Test
    void 승인_대기는_내_정보와_비밀번호_변경_탈퇴만_허용한다() {
        assertThat(ApprovalGateFilter.check(ApprovalStatus.PENDING, "GET", "/api/v1/users/me")).isNull();
        assertThat(ApprovalGateFilter.check(ApprovalStatus.PENDING, "DELETE", "/api/v1/users/me")).isNull();
        assertThat(ApprovalGateFilter.check(ApprovalStatus.PENDING, "PUT", "/api/v1/users/me/password")).isNull();

        assertThat(ApprovalGateFilter.check(ApprovalStatus.PENDING, "GET", "/api/v1/projects"))
                .isEqualTo(ErrorCode.NOT_APPROVED);
        assertThat(ApprovalGateFilter.check(ApprovalStatus.PENDING, "PATCH", "/api/v1/users/me"))
                .isEqualTo(ErrorCode.NOT_APPROVED);
        assertThat(ApprovalGateFilter.check(ApprovalStatus.PENDING, "GET", "/api/v1/users/me/password"))
                .isEqualTo(ErrorCode.NOT_APPROVED);
    }

    @Test
    void 반려된_사용자는_내_정보도_볼_수_없다() {
        assertThat(ApprovalGateFilter.check(ApprovalStatus.REJECTED, "GET", "/api/v1/users/me"))
                .isEqualTo(ErrorCode.ACCOUNT_REJECTED);
        assertThat(ApprovalGateFilter.check(ApprovalStatus.REJECTED, "GET", "/api/v1/projects"))
                .isEqualTo(ErrorCode.ACCOUNT_REJECTED);
    }
}
