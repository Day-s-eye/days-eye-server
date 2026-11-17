package com.dayseye.server.common.ratelimit;

import java.time.Clock;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 최근 1분 동안의 요청 시각을 키(API 이름 + IP)마다 기억해 한도를 넘으면 거절한다 (슬라이딩 윈도).
 * 서버 메모리에만 있으므로 서버를 다시 켜면 초기화된다 (서버 1대 전제, 명세의 "서버 메모리 기준").
 * 같은 키의 확인·기록은 ConcurrentHashMap.compute 안에서 한 번에 하므로 동시에 와도 한도를 넘지 않는다.
 */
@Component
public class IpRateLimiter {

    private static final long WINDOW_MILLIS = Duration.ofMinutes(1).toMillis();

    private final ConcurrentHashMap<String, Deque<Long>> hits = new ConcurrentHashMap<>();
    private final RateLimitProperties properties;
    private final Clock clock;

    public IpRateLimiter(RateLimitProperties properties, Clock clock) {
        this.properties = properties;
        this.clock = clock;
    }

    /** 한도 안이면 이번 요청을 기록하고 true, 넘었으면 기록하지 않고 false */
    public boolean tryAcquire(String key) {
        long now = clock.millis();
        boolean[] allowed = {false};
        hits.compute(key, (k, times) -> {
            Deque<Long> window = times == null ? new ArrayDeque<>() : times;
            dropExpired(window, now);
            if (window.size() < properties.perIpPerMinute()) {
                window.addLast(now);
                allowed[0] = true;
            }
            return window;
        });
        return allowed[0];
    }

    /** 1분 넘게 요청이 없는 키를 지운다 (메모리가 계속 늘지 않도록) */
    @Scheduled(fixedDelay = 60_000)
    void evictIdle() {
        long now = clock.millis();
        for (String key : hits.keySet()) {
            hits.computeIfPresent(key, (k, window) -> {
                dropExpired(window, now);
                return window.isEmpty() ? null : window;
            });
        }
    }

    int trackedKeys() {
        return hits.size();
    }

    private static void dropExpired(Deque<Long> window, long now) {
        while (!window.isEmpty() && window.peekFirst() <= now - WINDOW_MILLIS) {
            window.pollFirst();
        }
    }
}
