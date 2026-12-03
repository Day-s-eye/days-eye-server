package com.dayseye.server.user.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDateTime;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * users 테이블 (사람 자체의 정보). 로그인 수단은 local_credentials, social_accounts에 따로 있다.
 * - enum은 DB에서 VARCHAR(30)이므로 @JdbcTypeCode(VARCHAR) (Hibernate 6.2+는 MySQL에서 네이티브 ENUM을 기대함)
 * - 시각은 UTC LocalDateTime. created_at은 가입 응답에 바로 내보내려고 서버 시각으로 넣고, updated_at은 DB가 채운다
 * - 승인·반려(processed_*)는 6단계 관리자 API에서 추가한다
 */
@Entity
@Table(name = "users")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class User {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 50)
    private String name;

    @Column(nullable = false, length = 255)
    private String email;

    @Column(length = 100)
    private String org;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "approval_status", nullable = false, length = 30)
    private ApprovalStatus approvalStatus;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(length = 30)
    private UserRole role;

    @Column(name = "processed_by")
    private Long processedBy;

    @Column(name = "processed_at")
    private LocalDateTime processedAt;

    @Column(name = "reject_reason", length = 255)
    private String rejectReason;

    @Column(name = "terms_agreed_at", nullable = false)
    private LocalDateTime termsAgreedAt;

    @Column(name = "last_login_at")
    private LocalDateTime lastLoginAt;

    @Column(name = "withdrawn_at")
    private LocalDateTime withdrawnAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at", nullable = false, insertable = false, updatable = false)
    private LocalDateTime updatedAt;

    /** 아이디 가입: 승인 대기(PENDING), 역할 없음. 약관 두 개에 모두 동의했을 때만 부른다 */
    public static User signUp(String name, String normalizedEmail, LocalDateTime nowUtc) {
        User user = new User();
        user.name = name;
        user.email = normalizedEmail;
        user.approvalStatus = ApprovalStatus.PENDING;
        user.termsAgreedAt = nowUtc;
        user.createdAt = nowUtc;
        return user;
    }

    public boolean isRejected() {
        return approvalStatus == ApprovalStatus.REJECTED;
    }

    public boolean isWithdrawn() {
        return withdrawnAt != null;
    }

    /**
     * 회원 탈퇴: 행은 남기고(작업·검수 기록의 참조) 개인정보를 익명 값으로 바꾼다.
     * 이메일은 UNIQUE라 id를 넣은 주소로 바꿔, 같은 이메일로 바로 다시 가입할 수 있게 한다.
     */
    public void withdraw(LocalDateTime nowUtc) {
        this.name = WITHDRAWN_NAME;
        this.email = withdrawnEmail(id);
        this.org = null;
        this.withdrawnAt = nowUtc;
    }

    public static final String WITHDRAWN_NAME = "탈퇴한 사용자";

    public static String withdrawnEmail(long userId) {
        return "withdrawn-" + userId + "@deleted.invalid";
    }

    /** 이름 수정 (PATCH /users/me). 앞뒤 공백을 지운 값을 받는다 */
    public void rename(String name) {
        this.name = name;
    }

    /** 역할 변경 (PUT /admin/users/{userId}/role). 승인된 사용자만 부른다 */
    public void changeRole(UserRole role) {
        this.role = role;
    }

    /**
     * 승인 해제 (POST /admin/users/{userId}/revoke): 승인 대기로 되돌린다. 역할·소속은 그대로, 반려 사유는 지우고 처리자·시각은 이번 처리로.
     * 승인된 제작 담당자에게만 부른다
     */
    public void revokeApproval(long adminId, LocalDateTime nowUtc) {
        this.approvalStatus = ApprovalStatus.PENDING;
        this.rejectReason = null;
        this.processedBy = adminId;
        this.processedAt = nowUtc;
    }

    /** 로그인 성공 시각 (로그인 방식과 관계없이 기록) */
    public void recordLogin(LocalDateTime nowUtc) {
        lastLoginAt = nowUtc;
    }
}
