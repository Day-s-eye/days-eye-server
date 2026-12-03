package com.dayseye.server.job.service;

import com.dayseye.server.common.error.BusinessException;
import com.dayseye.server.common.error.ErrorCode;
import com.dayseye.server.job.domain.JobType;
import com.dayseye.server.job.repository.JobRepository;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

/**
 * 작업 큐 (서버 쪽). 등록과 취소는 원인이 된 저장(업로드·재촬영·삭제 등)과 같은 트랜잭션에서 부른다 (CLAUDE.md 규칙 12).
 * 워커용 API는 없다. 워커는 DB에서 직접 선점·완료 보고한다 (docs/worker/작업_큐_계약.md).
 */
@Service
@RequiredArgsConstructor
public class JobService {

    private final JobRepository jobRepository;
    private final JsonMapper jsonMapper;

    /**
     * 페이지 사진의 OCR 작업 등록. payload에 워커가 읽을 원본 사진 키와 버전을 담는다.
     * 같은 페이지의 대기·진행 중 작업이 남아 있으면 409 JOB_IN_PROGRESS (재촬영은 먼저 취소하고 부른다).
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public long enqueueOcr(long bookId, long pageId, long imageId, String imageKey, int imageVersion, LocalDateTime nowUtc) {
        return enqueue(JobType.OCR, bookId, pageId, imageId,
                Map.of("imageKey", imageKey, "imageVersion", imageVersion), nowUtc);
    }

    /** 작업 등록. 같은 대상(종류·책·페이지)의 대기·진행 중 작업이 있으면 409 JOB_IN_PROGRESS */
    @Transactional(propagation = Propagation.MANDATORY)
    public long enqueue(JobType type, long bookId, Long pageId, Long imageId, Map<String, ?> payload, LocalDateTime nowUtc) {
        String payloadJson = payload == null ? null : jsonMapper.writeValueAsString(payload);
        try {
            return jobRepository.insert(type, bookId, pageId, imageId, payloadJson, nowUtc);
        } catch (DuplicateKeyException e) {
            throw new BusinessException(ErrorCode.JOB_IN_PROGRESS);
        }
    }

    /**
     * 프로젝트 안 모든 책의 대기·진행 중 작업과 끝나지 않은 시도 이력을 CANCELED로 (프로젝트 삭제). 프로젝트 행을 잠근 다음에 부른다.
     *
     * @return 취소한 작업 수
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public int cancelActiveJobsOfProject(long projectId, LocalDateTime nowUtc) {
        return cancel(jobRepository.lockActiveJobIdsOfProject(projectId), nowUtc);
    }

    /** 책들의 대기·진행 중 작업을 CANCELED로 (책 삭제, 회원 탈퇴). 프로젝트·책 행을 잠근 다음에 부른다 */
    @Transactional(propagation = Propagation.MANDATORY)
    public int cancelActiveJobsOfBooks(Collection<Long> bookIds, LocalDateTime nowUtc) {
        return cancel(jobRepository.lockActiveJobIdsOfBooks(bookIds), nowUtc);
    }

    /** 페이지의 대기·진행 중 OCR·교열 작업을 CANCELED로 (재촬영). 프로젝트·책·페이지 행을 잠근 다음에 부른다 */
    @Transactional(propagation = Propagation.MANDATORY)
    public int cancelActiveJobsOfPage(long pageId, LocalDateTime nowUtc) {
        return cancel(jobRepository.lockActiveJobIdsOfPage(pageId), nowUtc);
    }

    /**
     * 사진 이동: 페이지의 대기·진행 중 작업을 취소하고, 이 페이지의 모든 작업 기록을 받을 책으로 옮긴 뒤,
     * 취소한 작업을 같은 내용으로 받을 책에 다시 등록한다 (처리 중이던 워커의 결과는 버려지고 새 작업이 처음부터 처리).
     * 프로젝트·책·페이지 행을 잠근 다음에 부른다.
     *
     * @return 다시 등록한 작업 수
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public int moveJobsOfPage(long pageId, long targetBookId, LocalDateTime nowUtc) {
        List<JobRepository.ActiveJob> active = jobRepository.lockActiveJobsOfPage(pageId);
        cancel(active.stream().map(JobRepository.ActiveJob::id).toList(), nowUtc);
        jobRepository.moveJobsOfPage(pageId, targetBookId);
        for (JobRepository.ActiveJob job : active) {
            try {
                jobRepository.insert(job.type(), targetBookId, pageId, job.imageId(), job.payloadJson(), nowUtc);
            } catch (DuplicateKeyException e) {
                throw new BusinessException(ErrorCode.JOB_IN_PROGRESS);
            }
        }
        return active.size();
    }

    /**
     * 사진 삭제: 페이지의 모든 작업과 시도 이력을 실제로 지운다 (처리 중이던 워커의 보고는 반영될 행이 없어 버려진다).
     * 프로젝트·책·페이지 행을 잠그고, 이 작업을 가리키는 page_texts를 지운 다음에 부른다.
     *
     * @return 지운 작업 수
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public int deleteJobsOfPage(List<Long> lockedJobIds) {
        jobRepository.deleteJobs(lockedJobIds);
        return lockedJobIds.size();
    }

    /** 사진 삭제 전: 페이지의 모든 작업을 잠근다 (프로젝트·책·페이지 행을 잠근 다음에) */
    @Transactional(propagation = Propagation.MANDATORY)
    public List<Long> lockAllJobsOfPage(long pageId) {
        return jobRepository.lockAllJobIdsOfPage(pageId);
    }

    private int cancel(List<Long> jobIds, LocalDateTime nowUtc) {
        if (jobIds.isEmpty()) {
            return 0;
        }
        jobRepository.cancelOpenAttempts(jobIds, nowUtc);
        return jobRepository.cancelJobs(jobIds, nowUtc);
    }
}
