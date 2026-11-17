package com.dayseye.server.job.repository;

import com.dayseye.server.job.domain.JobStatus;
import com.dayseye.server.job.domain.JobType;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * jobs 조회·취소. 작업 엔티티와 등록·선점 규칙은 5단계에서 만든다 (4단계는 프로젝트 상세·삭제에 필요한 것만).
 */
@Repository
public class JobQueryRepository {

    private final NamedParameterJdbcTemplate jdbc;

    public JobQueryRepository(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** 가장 최근의 책 단위 작업(METADATA, HWP_EXPORT) */
    public Optional<BookJob> findLatestBookJob(long projectId) {
        List<BookJob> rows = jdbc.query("""
                SELECT type, status, last_error FROM jobs
                WHERE project_id = :projectId AND type IN ('METADATA', 'HWP_EXPORT')
                ORDER BY created_at DESC, id DESC LIMIT 1
                """, Map.of("projectId", projectId), (rs, i) -> new BookJob(
                JobType.valueOf(rs.getString("type")), JobStatus.valueOf(rs.getString("status")), rs.getString("last_error")));
        return rows.stream().findFirst();
    }

    /**
     * 프로젝트의 대기·진행 중 작업을 잠근다 (프로젝트 행을 잠근 다음에 부른다. 잠금 순서 projects → jobs → job_attempts)
     */
    public List<Long> lockActiveJobIds(long projectId) {
        return jdbc.queryForList("""
                SELECT id FROM jobs WHERE project_id = :projectId AND status IN ('PENDING', 'RUNNING') FOR UPDATE
                """, Map.of("projectId", projectId), Long.class);
    }

    /** 끝나지 않은 시도 이력을 CANCELED로 닫는다 */
    public int cancelOpenAttempts(List<Long> jobIds, LocalDateTime nowUtc) {
        return jdbc.update("""
                UPDATE job_attempts SET result = 'CANCELED', finished_at = :now
                WHERE job_id IN (:ids) AND finished_at IS NULL
                """, Map.of("ids", jobIds, "now", nowUtc));
    }

    /** 작업을 CANCELED로. 늦게 끝난 워커는 완료 보고 때 자기 작업이 아님을 보고 결과를 버린다 */
    public int cancelJobs(List<Long> jobIds, LocalDateTime nowUtc) {
        return jdbc.update("""
                UPDATE jobs SET status = 'CANCELED', finished_at = :now
                WHERE id IN (:ids) AND status IN ('PENDING', 'RUNNING')
                """, Map.of("ids", jobIds, "now", nowUtc));
    }

    /** 책 단위 작업 요약 (프로젝트 상세의 currentJob) */
    public record BookJob(JobType type, JobStatus status, String lastError) {
    }
}
