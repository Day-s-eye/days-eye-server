package com.dayseye.server.common.config;

import java.time.Clock;
import java.time.ZoneId;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * 서버 시각 기준. API 응답 시각은 서울 시간(+09:00), DB 저장은 UTC (JDBC·Hibernate 설정).
 * 시각이 필요한 곳은 Clock을 주입받아 쓴다 (테스트에서 고정 시각으로 바꿀 수 있게).
 */
@Configuration(proxyBeanMethods = false)
public class TimeConfig {

    public static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");

    @Bean
    Clock clock() {
        return Clock.system(SEOUL);
    }
}
