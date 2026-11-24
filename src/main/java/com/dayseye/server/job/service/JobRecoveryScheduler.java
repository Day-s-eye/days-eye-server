package com.dayseye.server.job.service;

import com.dayseye.server.common.util.DbTime;
import com.dayseye.server.job.repository.JobRepository;
import com.dayseye.server.job.repository.JobRepository.JobTarget;
import com.dayseye.server.job.service.JobRecoveryService.FailedJob;
import com.dayseye.server.notification.service.WorkerMailRelay;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 작업 큐 복구 스케줄러 (서버 1대에서만 돈다. 30초마다):
 * 1) 하트비트가 끊긴 RUNNING 작업 → PENDING (워커가 죽었거나 멈춤)
 * 2) 시도 횟수를 다 쓴 PENDING 작업 → FAILED + 후처리, 프로젝트별로 묶어 실패 메일
 * 3) 워커가 남긴 변환 완료 메일(BUILD_DONE) 발송 (WorkerMailRelay)
 * 시각 비교는 DB 시각으로 한다 (워커도 DB의 NOW()로 heartbeat_at을 쓴다).
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class JobRecoveryScheduler {

    private final JobRepository jobRepository;
    private final JobRecoveryService recoveryService;
    private final JobFailureNotifier failureNotifier;
    private final WorkerMailRelay workerMailRelay;
    private final JobProperties properties;
    private final DbTime dbTime;

    @Scheduled(fixedDelayString = "${app.jobs.recovery-interval}", initialDelayString = "${app.jobs.recovery-interval}")
    public void run() {
        if (!properties.recoveryEnabled()) {
            return;
        }
        try {
            recoverOnce();
        } catch (RuntimeException e) {
            log.error("작업 복구 스케줄러 실패", e);
        }
        try {
            workerMailRelay.relayPending();
        } catch (RuntimeException e) {
            log.error("워커 메일 발송 실패", e);
        }
    }

    /** 한 바퀴 실행 (테스트에서도 직접 부른다) */
    public Result recoverOnce() {
        LocalDateTime now = dbTime.nowUtc();
        LocalDateTime cutoff = now.minus(properties.heartbeatTimeout());
        int released = 0;
        for (long jobId : jobRepository.findTimedOutJobIds(cutoff, properties.batchSize())) {
            if (recoveryService.releaseIfTimedOut(jobId, cutoff, now)) {
                released++;
            }
        }

        Map<Long, List<FailedJob>> failuresByProject = new LinkedHashMap<>();
        for (JobTarget target : jobRepository.findExhaustedJobs(properties.batchSize())) {
            recoveryService.failIfExhausted(target, now).ifPresent(failed ->
                    failuresByProject.computeIfAbsent(failed.projectId(), id -> new ArrayList<>()).add(failed));
        }
        int failed = failuresByProject.values().stream().mapToInt(List::size).sum();
        int mails = 0;
        for (Map.Entry<Long, List<FailedJob>> entry : failuresByProject.entrySet()) {
            mails += failureNotifier.notify(entry.getKey(), entry.getValue());
        }
        if (released > 0 || failed > 0) {
            log.info("작업 복구: 다시 대기 {}건, 실패 확정 {}건, 실패 메일 {}통", released, failed, mails);
        }
        return new Result(released, failed, mails);
    }

    /** 한 바퀴의 결과 */
    public record Result(int released, int failed, int mails) {
    }
}
