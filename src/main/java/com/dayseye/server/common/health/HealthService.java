package com.dayseye.server.common.health;

import java.sql.Connection;
import java.sql.SQLException;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.time.temporal.ChronoUnit;
import javax.sql.DataSource;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.info.BuildProperties;
import org.springframework.stereotype.Service;

/** 서버 상태 확인: DB 연결까지 확인한다 (배포 후 확인, 서버 cron 상태 확인 스크립트용) */
@Slf4j
@Service
@RequiredArgsConstructor
public class HealthService {

    private static final int DB_CHECK_TIMEOUT_SECONDS = 2;

    private final DataSource dataSource;
    private final Clock clock;
    private final ObjectProvider<BuildProperties> buildProperties;

    public boolean isDatabaseUp() {
        try (Connection connection = dataSource.getConnection()) {
            return connection.isValid(DB_CHECK_TIMEOUT_SECONDS);
        } catch (SQLException e) {
            log.warn("DB 연결 확인 실패: {}", e.getMessage());
            return false;
        }
    }

    public HealthResponse up() {
        BuildProperties build = buildProperties.getIfAvailable();
        String version = build != null ? build.getVersion() : "unknown";
        OffsetDateTime now = OffsetDateTime.now(clock).truncatedTo(ChronoUnit.SECONDS);
        return new HealthResponse("UP", "UP", version, now);
    }
}
