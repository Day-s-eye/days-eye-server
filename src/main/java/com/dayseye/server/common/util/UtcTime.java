package com.dayseye.server.common.util;

import com.dayseye.server.common.config.TimeConfig;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;

/**
 * DB(DATETIME)에는 UTC 기준 LocalDateTime으로 저장하고, API로 내보낼 때만 서울 시간 OffsetDateTime으로 바꾼다.
 * DATETIME은 초 단위라 초 아래는 버린다.
 */
public final class UtcTime {

    private UtcTime() {
    }

    /** 지금 시각 (UTC, 초 단위) — 엔티티에 저장할 값 */
    public static LocalDateTime now(Clock clock) {
        return LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC).truncatedTo(ChronoUnit.SECONDS);
    }

    /** DB 값(UTC) → API 응답 값(서울 시간). null이면 null */
    public static OffsetDateTime toSeoul(LocalDateTime utc) {
        return utc == null ? null : utc.atOffset(ZoneOffset.UTC).atZoneSameInstant(TimeConfig.SEOUL).toOffsetDateTime();
    }
}
