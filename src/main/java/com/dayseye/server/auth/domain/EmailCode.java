package com.dayseye.server.auth.domain;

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
 * email_codes: 계정 복구 인증 코드. 코드 원문은 저장하지 않고 SHA-256 해시만 저장한다.
 * created_at은 서버 시각으로 넣는다 (60초 간격·24시간 횟수를 같은 시계로 세기 위해).
 * 확인할 때는 이 행을 FOR UPDATE로 잠근 뒤 바꾼다 (동시에 제출해도 한 번만 사용됨).
 */
@Entity
@Table(name = "email_codes")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class EmailCode {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 255)
    private String email;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(nullable = false, length = 30)
    private CodePurpose purpose;

    @Column(name = "code_hash", nullable = false, length = 64, columnDefinition = "char(64)")
    private String codeHash;

    @Column(name = "attempt_count", nullable = false)
    private int attemptCount;

    @Column(name = "expires_at", nullable = false)
    private LocalDateTime expiresAt;

    @Column(name = "used_at")
    private LocalDateTime usedAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    public static EmailCode issue(String email, CodePurpose purpose, String codeHash, LocalDateTime nowUtc,
                                  LocalDateTime expiresAt) {
        EmailCode code = new EmailCode();
        code.email = email;
        code.purpose = purpose;
        code.codeHash = codeHash;
        code.attemptCount = 0;
        code.expiresAt = expiresAt;
        code.createdAt = nowUtc;
        return code;
    }

    public boolean isUsed() {
        return usedAt != null;
    }

    public boolean isExpired(LocalDateTime nowUtc) {
        return !expiresAt.isAfter(nowUtc);
    }

    public void recordWrongAttempt() {
        attemptCount++;
    }

    public void markUsed(LocalDateTime nowUtc) {
        usedAt = nowUtc;
    }
}
