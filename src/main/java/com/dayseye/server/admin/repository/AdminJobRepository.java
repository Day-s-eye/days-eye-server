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
 * 관리자 화면용 조회 (작업 목록·시도 이력·전체 현황). 삭제된 프로젝트·책과 그 아래 작업·페이지는 보이지 않는다
 * (CLAUDE.md 규칙 10, 2026-11-18 결정: 삭제된 프로젝트의 작업은 재처리 404, 통계 제외).
 */
@Repository
public class AdminJobRepository {

    /** 삭제되지 않은 책·프로젝트의 작업만 (jobs j 뒤에 붙인다) */
    private static final String ACTIVE_JOIN = """
             JOIN books b ON b.id = j.book_id AND b.deleted_at IS NULL
             JOIN projects p ON p.id = b.project_id AND p.deleted_at IS NULL
            """;

    private static final String JOB_COLUMNS = """
            SELECT j.id, j.type, j.status, b.project_id, p.name AS project_name, j.book_id, b.title AS book_title,
                   j.page_id, pg.seq AS page_seq, j.attempts, j.max_attempts, j.last_error, j.created_at, j.started_at,
                   j.finished_at
            FROM jobs j
            """ + ACTIVE_JOIN + """
             LEFT JOIN pages pg ON pg.id = j.page_id
            """;

    private static final RowMapper<JobRow> JOB_ROW = (rs, i) -> new JobRow(rs.getLong("id"),
            JobType.valueOf(rs.getString("type")), JobStatus.valueOf(rs.getString("status")), rs.getLong("project_id"),
            rs.getString("project_name"), rs.getLong("book_id"), rs.getString("book_title"), rs.getObject("page_id", Long.class),
            rs.getObject("page_seq", Integer.class),
            rs.getInt("attempts"), rs.getInt("max_attempts"), rs.getString("last_error"),
            rs.getObject("created_at", LocalDateTime.class), rs.getObject("started_at", LocalDateTime.class),
            rs.getObject("finished_at", LocalDateTime.class));

    private final NamedParameterJdbcTemplate jdbc;

    public AdminJobRepository(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** 작업 목록 (최근 등록 순). 조건은 null이면 거르지 않는다 */
    public List<JobRow> search(JobStatus status, JobType type, Long projectId, Long bookId, int page, int size) {
        MapSqlParameterSource params = filters(status, type, projectId, bookId)
                .addValue("limit", size).addValue("offset", (long) page * size);
        return jdbc.query(JOB_COLUMNS + where() + " ORDER BY j.created_at DESC, j.id DESC LIMIT :limit OFFSET :offset",
                params, JOB_ROW);
    }

    public long count(JobStatus status, JobType type, Long projectId, Long bookId) {
        Long total = jdbc.queryForObject("SELECT COUNT(*) FROM jobs j" + ACTIVE_JOIN + where(),
                filters(status, type, projectId, bookId), Long.class);
        return total == null ? 0 : total;
    }

    /** 작업 하나 (삭제된 프로젝트·책의 작업이면 empty) */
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

    /** 전체 현황 (삭제된 프로젝트·책, 탈퇴한 사용자 제외) */
    public Counts counts() {
        Map<String, Long> users = groupCount(
                "SELECT approval_status AS k, COUNT(*) AS n FROM users WHERE withdrawn_at IS NULL GROUP BY approval_status");
        Map<String, Long> books = groupCount("SELECT b.status AS k, COUNT(*) AS n FROM books b"
                + " JOIN projects p ON p.id = b.project_id AND p.deleted_at IS NULL WHERE b.deleted_at IS NULL GROUP BY b.status");
        Map<String, Long> jobs = groupCount("SELECT j.status AS k, COUNT(*) AS n FROM jobs j" + ACTIVE_JOIN + " GROUP BY j.status");
        Long pages = jdbc.getJdbcTemplate().queryForObject("SELECT COUNT(*) FROM pages pg"
                + " JOIN books b ON b.id = pg.book_id AND b.deleted_at IS NULL"
                + " JOIN projects p ON p.id = b.project_id AND p.deleted_at IS NULL", Long.class);
        return new Counts(
                new AdminStats.UserCounts(users.getOrDefault("PENDING", 0L), users.getOrDefault("APPROVED", 0L),
                        users.getOrDefault("REJECTED", 0L)),
                new AdminStats.BookCounts(books.getOrDefault("CAPTURING", 0L), books.getOrDefault("METADATA_RUNNING", 0L),
                        books.getOrDefault("METADATA_REVIEW", 0L), books.getOrDefault("CONVERTING", 0L),
                        books.getOrDefault("FINAL_REVIEW", 0L), books.getOrDefault("COMPLETED", 0L)),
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

    private static MapSqlParameterSource filters(JobStatus status, JobType type, Long projectId, Long bookId) {
        return new MapSqlParameterSource()
                .addValue("status", status == null ? null : status.name())
                .addValue("type", type == null ? null : type.name())
                .addValue("projectId", projectId)
                .addValue("bookId", bookId);
    }

    private static String where() {
        return """
                 WHERE (:status IS NULL OR j.status = :status)
                   AND (:type IS NULL OR j.type = :type)
                   AND (:projectId IS NULL OR b.project_id = :projectId)
                   AND (:bookId IS NULL OR j.book_id = :bookId)
                """;
    }

    /** 작업 한 줄 (시각은 UTC) */
    public record JobRow(long id, JobType type, JobStatus status, long projectId, String projectName, long bookId,
                         String bookTitle, Long pageId,
                         Integer pageSeq, int attempts, int maxAttempts, String lastError, LocalDateTime createdAt,
                         LocalDateTime startedAt, LocalDateTime finishedAt) {

        public AdminJob toView(List<JobAttemptView> history) {
            return new AdminJob(id, type, status, projectId, projectName, bookId, bookTitle, pageId, pageSeq, attempts,
                    maxAttempts, lastError,
                    history, UtcTime.toSeoul(createdAt), UtcTime.toSeoul(startedAt), UtcTime.toSeoul(finishedAt));
        }
    }

    public record Counts(AdminStats.UserCounts users, AdminStats.BookCounts books, AdminStats.JobCounts jobs,
                         long totalPages) {
    }
}
