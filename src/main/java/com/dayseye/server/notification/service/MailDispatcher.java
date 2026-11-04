package com.dayseye.server.notification.service;

import com.dayseye.server.common.util.UtcTime;
import com.dayseye.server.notification.repository.NotificationLogRepository;
import java.time.Clock;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;

/**
 * 메일 발송(별도 스레드). 실패하면 바로 최대 3번까지 다시 보내고(간격 1초, 2초), 결과를 SENT / FAILED로 기록한다.
 * 재시도 스케줄러는 두지 않는다 (CLAUDE.md 확정된 구현 결정).
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class MailDispatcher {

    private static final int MAX_ERROR_LENGTH = 1000;

    private final MailGateway mailGateway;
    private final NotificationLogRepository repository;
    private final MailProperties properties;
    private final Clock clock;

    @Async("mailExecutor")
    public void dispatch(long notificationId, MailMessage message) {
        String lastError = null;
        for (int attempt = 1; attempt <= properties.maxAttempts(); attempt++) {
            try {
                mailGateway.send(message);
                repository.markSent(notificationId, attempt, UtcTime.now(clock));
                return;
            } catch (RuntimeException e) {
                lastError = summarize(e);
                log.warn("메일 발송 실패 (알림 {}번, {}회째): {}", notificationId, attempt, lastError);
                if (attempt < properties.maxAttempts() && !sleep(properties.retryBackoff().multipliedBy(attempt).toMillis())) {
                    break;
                }
            }
        }
        repository.markFailed(notificationId, properties.maxAttempts(), lastError);
    }

    private static String summarize(RuntimeException e) {
        String text = e.getClass().getSimpleName() + ": " + e.getMessage();
        return text.length() > MAX_ERROR_LENGTH ? text.substring(0, MAX_ERROR_LENGTH) : text;
    }

    private static boolean sleep(long millis) {
        try {
            Thread.sleep(millis);
            return true;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        }
    }
}
