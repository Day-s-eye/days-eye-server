package com.dayseye.server.notification.service;

import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * 워커가 남긴 메일(BUILD_DONE)을 가져가 보낸다 (2026-11-18 결정). 워커는 변환 완료 트랜잭션에서 notification_logs에
 * PENDING 행만 넣고, 서버가 복구 스케줄러와 같은 주기로 이것을 가져가 발송한다.
 * - 가져갈 때 attempts를 0 → 1로 바꿔 차지한다 (두 번 보내지 않게). 이후 MailDispatcher가 SENT/FAILED와 최종 시도 횟수를 기록
 * - 서버가 직접 만든 알림(가입·승인·실패 메일 등)은 커밋 직후 보내므로 여기서 다루지 않는다
 * - 메일 본문은 DB에 없으므로 종류와 프로젝트로 문구를 만든다
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class WorkerMailRelay {

    private static final String PREFIX = "[Day's eye] ";

    private final JdbcTemplate jdbc;
    private final MailDispatcher dispatcher;

    /** @return 발송을 시작한 메일 수 */
    public int relayPending() {
        List<Map<String, Object>> rows = jdbc.queryForList("""
                SELECT n.id, n.email, p.name, b.title FROM notification_logs n
                JOIN books b ON b.id = n.book_id
                JOIN projects p ON p.id = b.project_id
                WHERE n.type = 'BUILD_DONE' AND n.status = 'PENDING' AND n.attempts = 0
                ORDER BY n.id LIMIT 50
                """);
        int started = 0;
        for (Map<String, Object> row : rows) {
            long id = ((Number) row.get("id")).longValue();
            if (jdbc.update("UPDATE notification_logs SET attempts = 1 WHERE id = ? AND status = 'PENDING' AND attempts = 0", id) != 1) {
                continue;
            }
            dispatcher.dispatch(id, new MailMessage((String) row.get("email"), PREFIX + "변환 완료: " + row.get("title"), """
                    '%s' 프로젝트의 '%s' 책 HWP 변환이 끝났습니다.

                    완성 파일을 미리보기로 확인한 뒤 최종 승인해 주세요.
                    고칠 곳이 있으면 검수 화면으로 되돌려 DAISY 구조를 고친 뒤 다시 변환하면 됩니다.
                    """.formatted(row.get("name"), row.get("title"))));
            started++;
        }
        if (started > 0) {
            log.info("워커가 남긴 변환 완료 메일 {}통 발송 시작", started);
        }
        return started;
    }
}
