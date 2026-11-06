package com.dayseye.server.common.ratelimit;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

/** 슬라이딩 윈도 요청 제한과 접속자 IP 고르기 (단위 테스트) */
class IpRateLimiterTest {

    private final AtomicReference<Instant> now = new AtomicReference<>(Instant.parse("2026-11-06T00:00:00Z"));
    private final Clock clock = new Clock() {
        @Override
        public ZoneOffset getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(java.time.ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now.get();
        }
    };

    private final IpRateLimiter limiter = new IpRateLimiter(new RateLimitProperties(3), clock);

    @Test
    void 한도까지만_허용하고_1분이_지나면_다시_허용한다() {
        assertThat(limiter.tryAcquire("login|1.1.1.1")).isTrue();
        advance(Duration.ofSeconds(20));
        assertThat(limiter.tryAcquire("login|1.1.1.1")).isTrue();
        assertThat(limiter.tryAcquire("login|1.1.1.1")).isTrue();
        assertThat(limiter.tryAcquire("login|1.1.1.1")).isFalse();

        advance(Duration.ofSeconds(40)); // 첫 요청이 1분 밖으로 나감
        assertThat(limiter.tryAcquire("login|1.1.1.1")).isTrue();
        assertThat(limiter.tryAcquire("login|1.1.1.1")).isFalse();
    }

    @Test
    void IP와_API마다_따로_센다() {
        for (int i = 0; i < 3; i++) {
            limiter.tryAcquire("login|1.1.1.1");
        }

        assertThat(limiter.tryAcquire("login|1.1.1.1")).isFalse();
        assertThat(limiter.tryAcquire("login|2.2.2.2")).isTrue();
        assertThat(limiter.tryAcquire("signup|1.1.1.1")).isTrue();
    }

    @Test
    void 오래된_기록은_정리한다() {
        limiter.tryAcquire("login|1.1.1.1");
        limiter.tryAcquire("login|2.2.2.2");
        advance(Duration.ofMinutes(2));

        limiter.evictIdle();

        assertThat(limiter.trackedKeys()).isZero();
    }

    @Test
    void 접속자_IP는_X_Forwarded_For의_마지막_값() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRemoteAddr("172.16.0.1");
        assertThat(ClientIp.of(request)).isEqualTo("172.16.0.1");

        request.addHeader("X-Forwarded-For", "1.2.3.4, 5.6.7.8");
        assertThat(ClientIp.of(request)).isEqualTo("5.6.7.8");
    }

    private void advance(Duration duration) {
        now.updateAndGet(instant -> instant.plus(duration));
    }
}
