package com.dayseye.server.job.service;

import com.dayseye.server.job.repository.JobQueryRepository;
import java.time.LocalDateTime;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** 작업 큐. 4단계는 프로젝트 삭제 때의 취소만 (등록·선점·복구 스케줄러는 5단계) */
@Service
@RequiredArgsConstructor
public class JobService {

    private final JobQueryRepository jobRepository;

    /**
     * 프로젝트의 대기·진행 중 작업과 끝나지 않은 시도 이력을 CANCELED로. 원인이 된 저장(삭제 표시)과 같은 트랜잭션에서 부른다.
     *
     * @return 취소한 작업 수
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public int cancelActiveJobsOfProject(long projectId, LocalDateTime nowUtc) {
        List<Long> jobIds = jobRepository.lockActiveJobIds(projectId);
        if (jobIds.isEmpty()) {
            return 0;
        }
        jobRepository.cancelOpenAttempts(jobIds, nowUtc);
        return jobRepository.cancelJobs(jobIds, nowUtc);
    }
}
