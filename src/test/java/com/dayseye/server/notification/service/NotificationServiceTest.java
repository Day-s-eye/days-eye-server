package com.dayseye.server.notification.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.dayseye.server.IntegrationTest;
import com.dayseye.server.notification.domain.NotificationType;
import com.dayseye.server.support.FakeMailGateway;
import java.time.Duration;
import java.util.Map;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

/** 메일: 받는 사람마다 기록, 커밋된 뒤에만 발송, 실패 시 바로 3번까지 재시도 (CLAUDE.md 확정된 구현 결정) */
@IntegrationTest
class NotificationServiceTest {

    @Autowired
    NotificationService notificationService;
    @Autowired
    FakeMailGateway mailGateway;
    @Autowired
    TransactionTemplate transaction;
    @Autowired
    JdbcTemplate jdbc;

    @Test
    void 커밋된_뒤에_보내고_SENT로_기록한다() {
        String email = newEmail();

        transaction.executeWithoutResult(status -> notificationService.send(
                NotificationType.SIGNUP_REQUEST, null, null, new MailMessage(email, "가입 승인 요청", "본문")));

        waitUntil(() -> "SENT".equals(row(email).get("status")));
        assertThat(mailGateway.sentTo(email)).hasSize(1);
        assertThat(row(email)).containsEntry("attempts", 1).containsEntry("type", "SIGNUP_REQUEST");
        assertThat(row(email).get("sent_at")).isNotNull();
    }

    @Test
    void 트랜잭션이_롤백되면_기록도_발송도_없다() throws Exception {
        String email = newEmail();

        transaction.executeWithoutResult(status -> {
            notificationService.send(NotificationType.EMAIL_CODE, null, null, new MailMessage(email, "인증 코드", "123456"));
            status.setRollbackOnly();
        });

        Thread.sleep(300);
        assertThat(mailGateway.sentTo(email)).isEmpty();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM notification_logs WHERE email = ?", Integer.class, email)).isZero();
    }

    @Test
    void 실패하면_바로_다시_보내고_세_번_모두_실패하면_FAILED로_기록한다() {
        String email = newEmail();
        mailGateway.failNext(3);

        notificationService.send(NotificationType.APPROVAL_RESULT, null, null, new MailMessage(email, "승인 결과", "본문"));

        waitUntil(() -> "FAILED".equals(row(email).get("status")));
        assertThat(mailGateway.sentTo(email)).isEmpty();
        assertThat(row(email)).containsEntry("attempts", 3);
        assertThat((String) row(email).get("last_error")).contains("테스트용 발송 실패");
    }

    @Test
    void 두_번_실패해도_세_번째에_성공하면_SENT() {
        String email = newEmail();
        mailGateway.failNext(2);

        notificationService.send(NotificationType.REVIEW_REQUEST, null, null, new MailMessage(email, "검수 요청", "본문"));

        waitUntil(() -> "SENT".equals(row(email).get("status")));
        assertThat(row(email)).containsEntry("attempts", 3);
        assertThat(mailGateway.sentTo(email)).hasSize(1);
    }

    @Test
    void 메일_본문은_DB에_저장하지_않는다() {
        String email = newEmail();

        notificationService.send(NotificationType.EMAIL_CODE, null, null, new MailMessage(email, "인증 코드", "코드 482913"));

        waitUntil(() -> "SENT".equals(row(email).get("status")));
        assertThat(row(email).values()).noneMatch(v -> v != null && v.toString().contains("482913"));
    }

    private Map<String, Object> row(String email) {
        return jdbc.queryForMap("SELECT * FROM notification_logs WHERE email = ?", email);
    }

    private static String newEmail() {
        return "mail-" + UUID.randomUUID() + "@test.local";
    }

    private static void waitUntil(BooleanSupplier condition) {
        long deadline = System.nanoTime() + Duration.ofSeconds(10).toNanos();
        while (System.nanoTime() < deadline) {
            try {
                if (condition.getAsBoolean()) {
                    return;
                }
            } catch (RuntimeException ignored) {
                // 아직 행이 없을 수 있다
            }
            try {
                Thread.sleep(50);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            }
        }
        throw new AssertionError("10초 안에 조건을 만족하지 않았습니다");
    }
}
