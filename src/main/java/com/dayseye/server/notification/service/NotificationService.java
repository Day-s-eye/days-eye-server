package com.dayseye.server.notification.service;

import com.dayseye.server.notification.domain.NotificationLog;
import com.dayseye.server.notification.domain.NotificationType;
import com.dayseye.server.notification.repository.NotificationLogRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * 메일 알림. 받는 사람마다 notification_logs에 1행(PENDING)을 남기고, 트랜잭션이 커밋된 뒤에 별도 스레드에서 보낸다.
 * - 원인이 된 저장(가입 등)이 롤백되면 메일도 나가지 않는다
 * - API 응답은 메일 발송(SMTP)을 기다리지 않는다
 * 예: notificationService.send(NotificationType.SIGNUP_REQUEST, adminId, null, new MailMessage(email, 제목, 본문));
 */
@Service
@RequiredArgsConstructor
public class NotificationService {

    private final NotificationLogRepository repository;
    private final MailDispatcher dispatcher;

    @Transactional
    public void send(NotificationType type, Long userId, Long projectId, MailMessage message) {
        long id = repository.save(NotificationLog.pending(type, userId, message.to(), projectId)).getId();
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                dispatcher.dispatch(id, message);
            }
        });
    }
}
