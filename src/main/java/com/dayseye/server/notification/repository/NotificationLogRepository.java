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
}
