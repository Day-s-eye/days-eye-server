package com.dayseye.server.notification.repository;

import com.dayseye.server.notification.domain.NotificationLog;
import java.time.LocalDateTime;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

public interface NotificationLogRepository extends JpaRepository<NotificationLog, Long> {

    @Transactional
    @Modifying
    @Query("""
            update NotificationLog n
            set n.status = com.dayseye.server.notification.domain.NotificationStatus.SENT,
                n.attempts = :attempts, n.sentAt = :sentAt, n.lastError = null
            where n.id = :id
            """)
    int markSent(@Param("id") Long id, @Param("attempts") int attempts, @Param("sentAt") LocalDateTime sentAt);

    @Transactional
    @Modifying
    @Query("""
            update NotificationLog n
            set n.status = com.dayseye.server.notification.domain.NotificationStatus.FAILED,
                n.attempts = :attempts, n.lastError = :lastError
            where n.id = :id
            """)
    int markFailed(@Param("id") Long id, @Param("attempts") int attempts, @Param("lastError") String lastError);

    /**
     * 회원 탈퇴: 아직 보내지 않은 메일은 보내지 않고(FAILED), 보낸 기록의 주소는 익명 주소로 바꾼다.
     * MySQL은 SET을 왼쪽부터 적용하므로 status를 바꾸기 전에 lastError를 먼저 정한다
     */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("""
            update NotificationLog n
            set n.lastError = case when n.status = com.dayseye.server.notification.domain.NotificationStatus.PENDING
                                   then '회원 탈퇴' else n.lastError end,
                n.status = case when n.status = com.dayseye.server.notification.domain.NotificationStatus.PENDING
                                then com.dayseye.server.notification.domain.NotificationStatus.FAILED else n.status end,
                n.email = :email
            where n.userId = :userId
            """)
    int anonymizeForWithdrawal(@Param("userId") long userId, @Param("email") String email);
}
