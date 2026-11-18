package com.dayseye.server.common.util;

import java.time.LocalDateTime;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * DB 시각(UTC). 서버·워커가 바꾼 행의 updated_at은 DB 시각 기준이라, 폴링 응답의 serverTime은 DB 시각으로 준다.
 */
@Component
public class DbTime {

    private final JdbcTemplate jdbc;

    public DbTime(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public LocalDateTime nowUtc() {
        return jdbc.queryForObject("SELECT UTC_TIMESTAMP()", LocalDateTime.class);
    }
}
