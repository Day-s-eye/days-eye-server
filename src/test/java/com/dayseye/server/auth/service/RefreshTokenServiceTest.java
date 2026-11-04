package com.dayseye.server.auth.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.dayseye.server.IntegrationTest;
import com.dayseye.server.common.error.BusinessException;
import com.dayseye.server.common.error.ErrorCode;
import com.dayseye.server.common.util.TokenHasher;
import com.dayseye.server.support.TestUsers;
import com.dayseye.server.user.domain.ApprovalStatus;
import com.dayseye.server.user.domain.UserRole;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

/** 리프레시 토큰: 해시만 저장, 회전, 폐기, 동시 재발급 (CLAUDE.md 규칙 5) */
@IntegrationTest
class RefreshTokenServiceTest {

    @Autowired
    RefreshTokenService service;
    @Autowired
    JdbcTemplate jdbc;

    long userId;

    @BeforeEach
    void setUp() {
        userId = TestUsers.insert(jdbc, ApprovalStatus.APPROVED, UserRole.PRODUCER);
    }

    @Test
    void 원문은_저장하지_않고_SHA_256_해시만_저장한다() {
        RefreshTokenService.IssuedRefreshToken issued = service.issue(userId);

        List<String> hashes = jdbc.queryForList("SELECT token_hash FROM refresh_tokens WHERE user_id = ?", String.class, userId);
        assertThat(hashes).containsExactly(TokenHasher.sha256Hex(issued.token()));
        assertThat(hashes.get(0)).isNotEqualTo(issued.token()).hasSize(64);
        assertThat(issued.expiresInSeconds()).isEqualTo(1_209_600);
        // DB에 UTC로 정확히 14일(336시간) 뒤가 저장돼야 한다 (시간대가 섞이면 9시간 밀린다)
        Integer minutes = jdbc.queryForObject(
                "SELECT TIMESTAMPDIFF(MINUTE, UTC_TIMESTAMP(), expires_at) FROM refresh_tokens WHERE user_id = ?", Integer.class, userId);
        assertThat(minutes).isBetween(336 * 60 - 2, 336 * 60);
    }

    @Test
    void 회전하면_새_토큰이_나오고_이전_토큰은_다시_쓸_수_없다() {
        String first = service.issue(userId).token();

        RefreshTokenService.Rotation rotation = service.rotate(first);

        assertThat(rotation.userId()).isEqualTo(userId);
        assertThat(rotation.newToken().token()).isNotEqualTo(first);
        assertInvalid(() -> service.rotate(first));
        assertThat(service.rotate(rotation.newToken().token()).userId()).isEqualTo(userId);
    }

    @Test
    void 없는_토큰이나_만료된_토큰은_REFRESH_TOKEN_INVALID() {
        assertInvalid(() -> service.rotate("no-such-token"));

        String expired = "expired-token-for-test";
        jdbc.update("INSERT INTO refresh_tokens (user_id, token_hash, expires_at) VALUES (?, ?, UTC_TIMESTAMP() - INTERVAL 1 MINUTE)",
                userId, TokenHasher.sha256Hex(expired));
        assertInvalid(() -> service.rotate(expired));
    }

    @Test
    void 로그아웃은_여러_번_해도_오류가_없고_그_뒤로는_재발급이_안_된다() {
        String token = service.issue(userId).token();

        service.revoke(token);
        service.revoke(token);
        service.revoke("no-such-token");

        assertInvalid(() -> service.rotate(token));
    }

    @Test
    void 모든_기기_로그아웃은_그_사용자의_토큰을_전부_폐기한다() {
        String phone = service.issue(userId).token();
        String web = service.issue(userId).token();

        assertThat(service.revokeAll(userId)).isEqualTo(2);
        assertInvalid(() -> service.rotate(phone));
        assertInvalid(() -> service.rotate(web));
    }

    @Test
    void 같은_토큰으로_동시에_재발급하면_하나만_성공한다() throws Exception {
        String token = service.issue(userId).token();
        CountDownLatch start = new CountDownLatch(1);
        Callable<Boolean> attempt = () -> {
            start.await();
            try {
                service.rotate(token);
                return true;
            } catch (BusinessException e) {
                return false;
            }
        };

        ExecutorService pool = Executors.newFixedThreadPool(4);
        try {
            List<Future<Boolean>> results = List.of(pool.submit(attempt), pool.submit(attempt),
                    pool.submit(attempt), pool.submit(attempt));
            start.countDown();
            long successes = 0;
            for (Future<Boolean> result : results) {
                if (result.get()) {
                    successes++;
                }
            }
            assertThat(successes).isEqualTo(1);
        } finally {
            pool.shutdownNow();
        }
    }

    private static void assertInvalid(Runnable call) {
        assertThatThrownBy(call::run)
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).errorCode())
                .isEqualTo(ErrorCode.REFRESH_TOKEN_INVALID);
    }
}
