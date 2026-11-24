package com.dayseye.server.job.service;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 작업 큐 복구 스케줄러 설정 (app.jobs).
 *
 * @param recoveryEnabled  스케줄러를 돌릴지 (테스트에서는 끄고 recoverOnce를 직접 부른다)
 * @param heartbeatTimeout 진행 중 작업의 하트비트가 이보다 오래 없으면 워커가 죽은 것으로 보고 다시 대기로
 * @param batchSize        한 번에 다룰 작업 수
 */
@ConfigurationProperties("app.jobs")
public record JobProperties(boolean recoveryEnabled, Duration heartbeatTimeout, int batchSize) {
}
