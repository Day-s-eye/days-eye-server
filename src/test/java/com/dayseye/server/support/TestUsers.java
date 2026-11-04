package com.dayseye.server.support;

import com.dayseye.server.user.domain.ApprovalStatus;
import com.dayseye.server.user.domain.UserRole;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;

/** 테스트용 사용자를 DB에 바로 넣는다 (가입 API는 3단계). 테스트끼리 겹치지 않게 이메일을 매번 새로 만든다 */
public final class TestUsers {

    private TestUsers() {
    }

    public static long insert(JdbcTemplate jdbc, ApprovalStatus status, UserRole role) {
        String email = "user-" + UUID.randomUUID() + "@test.local";
        jdbc.update("""
                INSERT INTO users (name, email, approval_status, role, terms_agreed_at)
                VALUES ('테스트 사용자', ?, ?, ?, UTC_TIMESTAMP())
                """, email, status.name(), role == null ? null : role.name());
        return jdbc.queryForObject("SELECT id FROM users WHERE email = ?", Long.class, email);
    }
}
