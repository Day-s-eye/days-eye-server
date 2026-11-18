package com.dayseye.server.admin.repository;

import com.dayseye.server.admin.dto.AdminJob;
import com.dayseye.server.admin.dto.AdminStats;
import com.dayseye.server.admin.dto.JobAttemptView;
import com.dayseye.server.common.util.UtcTime;
import com.dayseye.server.job.domain.JobStatus;
import com.dayseye.server.job.domain.JobType;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * 관리자 화면용 조회 (작업 목록·시도 이력·전체 현황). 삭제된 프로젝트와 그 아래 작업·페이지는 보이지 않는다
 * (CLAUDE.md 규칙 10, 2026-11-18 결정: 삭제된 프로젝트의 작업은 재처리 404, 통계 제외).
 */
@Repository
public class AdminJobRepository {

    private static final String JOB_COLUMNS = """
            SELECT j.id, j.type, j.status, j.project_id, p.name AS project_name, j.page_id, pg.seq AS page_seq,
                   j.attempts, j.max_attempts, j.last_error, j.created_at, j.started_at, j.finished_at
            FROM jobs j
            JOIN projects p ON p.id = j.project_id AND p.deleted_at IS NULL
            LEFT JOIN pages pg ON pg.id = j.page_id
            """;

    private static final RowMapper<JobRow> JOB_ROW = (rs, i) -> new JobRow(rs.getLong("id"),
            JobType.valueOf(rs.getString("type")), JobStatus.valueOf(rs.getString("status")), rs.getLong("project_id"),
            rs.getString("project_name"), rs.getObject("page_id", Long.class), rs.getObject("page_seq", Integer.class),
            rs.getInt("attempts"), rs.getInt("max_attempts"), rs.getString("last_error"),
            rs.getObject("created_at", LocalDateTime.class), rs.getObject("started_at", LocalDateTime.class),
            rs.getObject("finished_at", LocalDateTime.class));

    private final NamedParameterJdbcTemplate jdbc;

    public AdminJobRepository(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** 작업 목록 (최근 등록 순). 조건은 null이면 거르지 않는다 */
    public List<JobRow> search(JobStatus status, JobType type, Long projectId, int page, int size) {
        MapSqlParameterSource params = filters(status, type, projectId)
                .addValue("limit", size).addValue("offset", (long) page * size);
        return jdbc.query(JOB_COLUMNS + where() + " ORDER BY j.created_at DESC, j.id DESC LIMIT :limit OFFSET :offset",
                params, JOB_ROW);
    }

    public long count(JobStatus status, JobType type, Long projectId) {
        Long total = jdbc.queryForObject("""
                SELECT COUNT(*) FROM jobs j JOIN projects p ON p.id = j.project_id AND p.deleted_at IS NULL
                """ + where(), filters(status, type, projectId), Long.class);
        return total == null ? 0 : total;
    }

    /** 작업 하나 (삭제된 프로젝트의 작업이면 empty) */
    public Optional<JobRow> find(long jobId) {
        List<JobRow> rows = jdbc.query(JOB_COLUMNS + " WHERE j.id = :id", Map.of("id", jobId), JOB_ROW);
        return rows.stream().findFirst();
    }

    /** 작업 id → 시도 이력 (시도 번호 순) */
    public Map<Long, List<JobAttemptView>> attempts(List<Long> jobIds) {
        Map<Long, List<JobAttemptView>> result = new HashMap<>();
        if (jobIds.isEmpty()) {
            return result;
        }
        jdbc.query("""
                SELECT job_id, attempt_no, worker_id, result, error_message, started_at, finished_at FROM job_attempts
                WHERE job_id IN (:ids) ORDER BY job_id, attempt_no
                """, Map.of("ids", jobIds), rs -> {
            result.computeIfAbsent(rs.getLong("job_id"), id -> new ArrayList<>()).add(new JobAttemptView(
                    rs.getInt("attempt_no"), rs.getString("worker_id"), rs.getString("result"), rs.getString("error_message"),
                    UtcTime.toSeoul(rs.getObject("started_at", LocalDateTime.class)),
                    UtcTime.toSeoul(rs.getObject("finished_at", LocalDateTime.class))));
        });
        return result;
    }

    /** 전체 현황 (삭제된 프로젝트 제외) */
    public Counts counts() {
        Map<String, Long> users = groupCount("SELECT approval_status AS k, COUNT(*) AS n FROM users GROUP BY approval_status");
        Map<String, Long> projects = groupCount(
                "SELECT status AS k, COUNT(*) AS n FROM projects WHERE deleted_at IS NULL GROUP BY status");
        Map<String, Long> jobs = groupCount("""
                SELECT j.status AS k, COUNT(*) AS n FROM jobs j
                JOIN projects p ON p.id = j.project_id AND p.deleted_at IS NULL GROUP BY j.status
                """);
        Long pages = jdbc.getJdbcTemplate().queryForObject("""
                SELECT COUNT(*) FROM pages pg JOIN projects p ON p.id = pg.project_id AND p.deleted_at IS NULL
                """, Long.class);
        return new Counts(
                new AdminStats.UserCounts(users.getOrDefault("PENDING", 0L), users.getOrDefault("APPROVED", 0L),
                        users.getOrDefault("REJECTED", 0L)),
                new AdminStats.ProjectCounts(projects.getOrDefault("CAPTURING", 0L), projects.getOrDefault("METADATA_RUNNING", 0L),
                        projects.getOrDefault("METADATA_REVIEW", 0L), projects.getOrDefault("CONVERTING", 0L),
                        projects.getOrDefault("FINAL_REVIEW", 0L), projects.getOrDefault("COMPLETED", 0L)),
                new AdminStats.JobCounts(jobs.getOrDefault("PENDING", 0L), jobs.getOrDefault("RUNNING", 0L),
                        jobs.getOrDefault("DONE", 0L), jobs.getOrDefault("FAILED", 0L), jobs.getOrDefault("CANCELED", 0L)),
                pages == null ? 0 : pages);
    }

    private Map<String, Long> groupCount(String sql) {
        Map<String, Long> result = new HashMap<>();
        jdbc.getJdbcTemplate().query(sql, rs -> {
            result.put(rs.getString("k"), rs.getLong("n"));
        });
        return result;
    }

    private static MapSqlParameterSource filters(JobStatus status, JobType type, Long projectId) {
        return new MapSqlParameterSource()
                .addValue("status", status == null ? null : status.name())
                .addValue("type", type == null ? null : type.name())
                .addValue("projectId", projectId);
    }

    private static String where() {
        return """
                 WHERE (:status IS NULL OR j.status = :status)
                   AND (:type IS NULL OR j.type = :type)
                   AND (:projectId IS NULL OR j.project_id = :projectId)
                """;
    }

    /** 작업 한 줄 (시각은 UTC) */
    public record JobRow(long id, JobType type, JobStatus status, long projectId, String projectName, Long pageId,
                         Integer pageSeq, int attempts, int maxAttempts, String lastError, LocalDateTime createdAt,
                         LocalDateTime startedAt, LocalDateTime finishedAt) {

        public AdminJob toView(List<JobAttemptView> history) {
            return new AdminJob(id, type, status, projectId, projectName, pageId, pageSeq, attempts, maxAttempts, lastError,
                    history, UtcTime.toSeoul(createdAt), UtcTime.toSeoul(startedAt), UtcTime.toSeoul(finishedAt));
        }
    }

    public record Counts(AdminStats.UserCounts users, AdminStats.ProjectCounts projects, AdminStats.JobCounts jobs,
                         long totalPages) {
    }
}
