package com.dayseye.server.auth.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.PostLoad;
import jakarta.persistence.PostPersist;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;
import java.time.Duration;
import java.time.LocalDateTime;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.springframework.data.domain.Persistable;

/**
 * local_credentials: 아이디·비밀번호 로그인 수단 (users와 1:1, 아이디로 가입한 사람만 행이 있음).
 * 연속 실패 잠금: 비밀번호를 틀릴 때마다 failed_login_count+1, 정해진 횟수(5)가 되면 locked_until = 지금 + 10분.
 * 실패 횟수를 바꾸는 쪽은 이 행을 FOR UPDATE로 잠근 뒤 바꾼다 (동시에 여러 번 틀려도 빠짐없이 센다).
 * user_id를 직접 정하는 엔티티라 Persistable로 "새 행"임을 알려 save()가 불필요한 SELECT 없이 INSERT하게 한다.
 */
@Entity
@Table(name = "local_credentials")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class LocalCredential implements Persistable<Long> {

    @Id
    @Column(name = "user_id")
    private Long userId;

    @Column(name = "login_id", nullable = false, length = 50)
    private String loginId;

    @Column(name = "password_hash", nullable = false, length = 100)
    private String passwordHash;

    @Column(name = "failed_login_count", nullable = false)
    private int failedLoginCount;

    @Column(name = "locked_until")
    private LocalDateTime lockedUntil;

    @Column(name = "created_at", nullable = false, insertable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at", nullable = false, insertable = false, updatable = false)
    private LocalDateTime updatedAt;

    @Transient
    private boolean isNew;

    public static LocalCredential create(long userId, String loginId, String passwordHash) {
        LocalCredential credential = new LocalCredential();
        credential.userId = userId;
        credential.loginId = loginId;
        credential.passwordHash = passwordHash;
        credential.failedLoginCount = 0;
        credential.isNew = true;
        return credential;
    }

    /** 지금 잠겨 있는지 */
    public boolean isLocked(LocalDateTime nowUtc) {
        return lockedUntil != null && lockedUntil.isAfter(nowUtc);
    }

    /** 잠금 시간이 지났으면 잠금을 풀고 실패 횟수를 0부터 다시 센다 */
    public void releaseExpiredLock(LocalDateTime nowUtc) {
        if (lockedUntil != null && !lockedUntil.isAfter(nowUtc)) {
            lockedUntil = null;
            failedLoginCount = 0;
        }
    }

    /** 비밀번호를 틀림: 횟수 +1, 정해진 횟수가 되면 잠금 */
    public void recordFailure(LocalDateTime nowUtc, int maxFailures, Duration lockDuration) {
        failedLoginCount++;
        if (failedLoginCount >= maxFailures) {
            lockedUntil = nowUtc.plus(lockDuration);
        }
    }

    /** 비밀번호를 맞힘: 실패 횟수 초기화 */
    public void recordSuccess() {
        failedLoginCount = 0;
        lockedUntil = null;
    }

    /** 비밀번호 변경·재설정: 새 해시로 바꾸고 잠금·실패 횟수 초기화 */
    public void changePassword(String newPasswordHash) {
        passwordHash = newPasswordHash;
        recordSuccess();
    }

    @Override
    public Long getId() {
        return userId;
    }

    @Override
    public boolean isNew() {
        return isNew;
    }

    @PostLoad
    @PostPersist
    void markNotNew() {
        isNew = false;
    }
}
