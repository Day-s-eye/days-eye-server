package com.dayseye.server.job.repository;

import com.dayseye.server.job.domain.JobStatus;
import com.dayseye.server.job.domain.JobType;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Repository;

/**
 * jobs·job_attempts (작업 큐). 워커(Python)도 같은 테이블을 직접 쓰므로 엔티티 대신 SQL로 다룬다.
 * 선점·완료 보고 규칙은 docs/worker/작업_큐_계약.md, 상태 전이는 CLAUDE.md "상태 전이".
 * 잠금 순서는 projects → books → pages → jobs → job_attempts로 고정한다 (호출하는 쪽이 앞의 행을 먼저 잠근다).
 */
@Repository
public class JobRepository {

    private final NamedParameterJdbcTemplate jdbc;

    public JobRepository(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    // ───────── 등록·취소 (API, 원인이 된 저장과 같은 트랜잭션) ─────────

    /**
     * 작업 등록 (PENDING). 같은 대상의 대기·진행 중 작업이 이미 있으면 jobs.active_key UNIQUE에 걸려
     * DuplicateKeyException (JobService가 409 JOB_IN_PROGRESS로 바꾼다).
     *
     * @param payloadJson 입력 정보 JSON (S3 키 등). 없으면 null
     */
    public long insert(JobType type, long bookId, Long pageId, Long imageId, String payloadJson, LocalDateTime nowUtc) {
        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("type", type.name())
                .addValue("bookId", bookId)
                .addValue("pageId", pageId)
                .addValue("imageId", imageId)
                .addValue("payload", payloadJson)
                .addValue("now", nowUtc);
        KeyHolder keys = new GeneratedKeyHolder();
        jdbc.update("""
                INSERT INTO jobs (type, book_id, page_id, image_id, status, payload, available_at, created_at, updated_at)
                VALUES (:type, :bookId, :pageId, :imageId, 'PENDING', CAST(:payload AS JSON), :now, :now, :now)
                """, params, keys, new String[] {"id"});
        return keys.getKey().longValue();
    }

    /**
     * 프로젝트 안 모든 책의 대기·진행 중 작업을 잠근다 (프로젝트 행을 잠근 다음에).
     * books는 하위 질의라 잠그지 않는다 (작업 행만 잠가 워커의 books → jobs 순서와 엇갈리지 않게)
     */
    public List<Long> lockActiveJobIdsOfProject(long projectId) {
        return jdbc.queryForList("""
                SELECT id FROM jobs
                WHERE book_id IN (SELECT b.id FROM books b WHERE b.project_id = :projectId)
                  AND status IN ('PENDING', 'RUNNING') FOR UPDATE
                """, Map.of("projectId", projectId), Long.class);
    }

    /** 책들의 대기·진행 중 작업을 잠근다 (책 삭제·회원 탈퇴. 프로젝트·책 행을 잠근 다음에) */
    public List<Long> lockActiveJobIdsOfBooks(Collection<Long> bookIds) {
        if (bookIds.isEmpty()) {
            return List.of();
        }
        return jdbc.queryForList("""
                SELECT id FROM jobs WHERE book_id IN (:bookIds) AND status IN ('PENDING', 'RUNNING') FOR UPDATE
                """, Map.of("bookIds", bookIds), Long.class);
    }

    /** 페이지의 대기·진행 중 작업(OCR·교열)을 잠근다 (프로젝트·페이지 행을 잠근 다음에) */
    public List<Long> lockActiveJobIdsOfPage(long pageId) {
        return jdbc.queryForList("""
                SELECT id FROM jobs WHERE page_id = :pageId AND status IN ('PENDING', 'RUNNING') FOR UPDATE
                """, Map.of("pageId", pageId), Long.class);
    }

    /** 페이지의 대기·진행 중 작업을 잠그고 다시 등록할 때 필요한 값을 읽는다 (사진 이동. 프로젝트·책·페이지 행을 잠근 다음에) */
    public List<ActiveJob> lockActiveJobsOfPage(long pageId) {
        return jdbc.query("""
                SELECT id, type, image_id, CAST(payload AS CHAR) AS payload FROM jobs
                WHERE page_id = :pageId AND status IN ('PENDING', 'RUNNING') ORDER BY id FOR UPDATE
                """, Map.of("pageId", pageId), (rs, i) -> new ActiveJob(rs.getLong("id"), JobType.valueOf(rs.getString("type")),
                rs.getObject("image_id", Long.class), rs.getString("payload")));
    }

    /** 페이지의 모든 작업 기록을 다른 책으로 (사진 이동. 대기·진행 중 작업은 먼저 취소한다) */
    public int moveJobsOfPage(long pageId, long bookId) {
        return jdbc.update("UPDATE jobs SET book_id = :bookId WHERE page_id = :pageId",
                Map.of("pageId", pageId, "bookId", bookId));
    }

    /** 페이지의 모든 작업을 잠근다 (사진 삭제. 프로젝트·책·페이지 행을 잠근 다음에) */
    public List<Long> lockAllJobIdsOfPage(long pageId) {
        return jdbc.queryForList("SELECT id FROM jobs WHERE page_id = :pageId ORDER BY id FOR UPDATE",
                Map.of("pageId", pageId), Long.class);
    }

    /** 작업과 그 시도 이력을 실제로 지운다 (사진 삭제. 이 작업을 가리키는 page_texts를 먼저 지운 다음에) */
    public void deleteJobs(List<Long> jobIds) {
        if (jobIds.isEmpty()) {
            return;
        }
        jdbc.update("DELETE FROM job_attempts WHERE job_id IN (:ids)", Map.of("ids", jobIds));
        jdbc.update("DELETE FROM jobs WHERE id IN (:ids)", Map.of("ids", jobIds));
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

    // ───────── 조회 (화면 표시) ─────────

    /** 가장 최근의 책 단위 작업(METADATA, HWP_EXPORT). 책 상세의 currentJob */
    public Optional<JobSummary> findLatestBookJob(long bookId) {
        List<JobSummary> rows = jdbc.query("""
                SELECT type, status, last_error FROM jobs
                WHERE book_id = :bookId AND type IN ('METADATA', 'HWP_EXPORT')
                ORDER BY created_at DESC, id DESC LIMIT 1
                """, Map.of("bookId", bookId), (rs, i) -> new JobSummary(
                JobType.valueOf(rs.getString("type")), JobStatus.valueOf(rs.getString("status")), rs.getString("last_error")));
        return rows.stream().findFirst();
    }

    /** 페이지의 현재 사진에 대한 가장 최근 OCR·교열 작업 (페이지 상세의 processing) */
    public Optional<JobSummary> findLatestPageJob(long pageId, long imageId) {
        List<JobSummary> rows = jdbc.query("""
                SELECT type, status, last_error FROM jobs
                WHERE page_id = :pageId AND image_id = :imageId AND type IN ('OCR', 'PROOFREAD')
                ORDER BY id DESC LIMIT 1
                """, Map.of("pageId", pageId, "imageId", imageId), (rs, i) -> new JobSummary(
                JobType.valueOf(rs.getString("type")), JobStatus.valueOf(rs.getString("status")), rs.getString("last_error")));
        return rows.stream().findFirst();
    }

    /** 책 모든 페이지의 현재 사진에 대한 가장 최근 OCR·교열 작업. 페이지 id → 작업 (목록을 한 번에) */
    public Map<Long, JobSummary> findLatestPageJobs(long bookId) {
        Map<Long, JobSummary> result = new HashMap<>();
        jdbc.query("""
                SELECT j.page_id, j.type, j.status, j.last_error FROM jobs j
                JOIN (SELECT jj.page_id, MAX(jj.id) AS id
                      FROM jobs jj JOIN pages p ON p.id = jj.page_id AND p.current_image_id = jj.image_id
                      WHERE p.book_id = :bookId AND jj.type IN ('OCR', 'PROOFREAD')
                      GROUP BY jj.page_id) latest ON latest.id = j.id
                """, Map.of("bookId", bookId), rs -> {
            result.put(rs.getLong("page_id"), new JobSummary(JobType.valueOf(rs.getString("type")),
                    JobStatus.valueOf(rs.getString("status")), rs.getString("last_error")));
        });
        return result;
    }

    // ───────── 복구 스케줄러 ─────────

    /** 하트비트가 끊긴 진행 중 작업 (마지막 하트비트, 없으면 선점 시각이 cutoff보다 오래됨) */
    public List<Long> findTimedOutJobIds(LocalDateTime cutoffUtc, int limit) {
        return jdbc.queryForList("""
                SELECT id FROM jobs
                WHERE status = 'RUNNING' AND COALESCE(heartbeat_at, locked_at) < :cutoff
                ORDER BY id LIMIT :limit
                """, Map.of("cutoff", cutoffUtc, "limit", limit), Long.class);
    }

    /** 위 조건을 다시 확인하며 잠근다. 그사이 워커가 완료했거나 하트비트를 보냈으면 비어 있다 */
    public boolean lockIfTimedOut(long jobId, LocalDateTime cutoffUtc) {
        return !jdbc.queryForList("""
                SELECT id FROM jobs
                WHERE id = :id AND status = 'RUNNING' AND COALESCE(heartbeat_at, locked_at) < :cutoff
                FOR UPDATE
                """, Map.of("id", jobId, "cutoff", cutoffUtc), Long.class).isEmpty();
    }

    /** 하트비트 끊김: 시도 이력을 TIMEOUT으로 닫고 작업을 다시 대기로 (다음 선점 때 attempts가 하나 더 늘어난다) */
    public void releaseTimedOut(long jobId, String reason, LocalDateTime nowUtc) {
        Map<String, Object> params = Map.of("id", jobId, "reason", reason, "now", nowUtc);
        jdbc.update("""
                UPDATE job_attempts SET result = 'TIMEOUT', error_message = :reason, finished_at = :now
                WHERE job_id = :id AND finished_at IS NULL
                """, params);
        jdbc.update("""
                UPDATE jobs SET status = 'PENDING', worker_id = NULL, locked_at = NULL, heartbeat_at = NULL,
                                available_at = :now, last_error = :reason
                WHERE id = :id AND status = 'RUNNING'
                """, params);
    }

    /** 시도 횟수를 다 쓴 대기 작업 (FAILED로 확정할 대상) */
    public List<JobTarget> findExhaustedJobs(int limit) {
        return jdbc.query("""
                SELECT id, type, book_id, page_id, image_id FROM jobs
                WHERE status = 'PENDING' AND attempts >= max_attempts
                ORDER BY id LIMIT :limit
                """, Map.of("limit", limit), (rs, i) -> new JobTarget(rs.getLong("id"), JobType.valueOf(rs.getString("type")),
                rs.getLong("book_id"), rs.getObject("page_id", Long.class), rs.getObject("image_id", Long.class)));
    }

    /** 위 조건을 다시 확인하며 잠근다 (책·페이지를 먼저 잠근 다음에). 마지막 실패 사유를 돌려준다 */
    public Optional<String> lockIfExhausted(long jobId) {
        List<String> rows = jdbc.query("""
                SELECT last_error FROM jobs
                WHERE id = :id AND status = 'PENDING' AND attempts >= max_attempts
                FOR UPDATE
                """, Map.of("id", jobId), (rs, i) -> rs.getString("last_error") == null ? "" : rs.getString("last_error"));
        return rows.stream().findFirst();
    }

    public void markFailed(long jobId, LocalDateTime nowUtc) {
        jdbc.update("""
                UPDATE jobs SET status = 'FAILED', finished_at = :now
                WHERE id = :id AND status = 'PENDING'
                """, Map.of("id", jobId, "now", nowUtc));
    }

    // ───────── 관리자 재처리 ─────────

    /** 재처리 전에 작업을 잠그고 지금 상태를 읽는다 (프로젝트·책·페이지 행을 먼저 잠근 다음에) */
    public Optional<JobTarget> lockForRetry(long jobId) {
        List<JobTarget> rows = jdbc.query("""
                SELECT id, type, book_id, page_id, image_id, status FROM jobs WHERE id = :id FOR UPDATE
                """, Map.of("id", jobId), (rs, i) -> new JobTarget(rs.getLong("id"), JobType.valueOf(rs.getString("type")),
                rs.getLong("book_id"), rs.getObject("page_id", Long.class), rs.getObject("image_id", Long.class)));
        return rows.stream().findFirst();
    }

    public JobStatus statusOf(long jobId) {
        return JobStatus.valueOf(jdbc.queryForObject("SELECT status FROM jobs WHERE id = :id", Map.of("id", jobId), String.class));
    }

    /**
     * FAILED → PENDING. attempts는 그대로 두고 max_attempts = attempts + 3 (시도 번호가 이어져 job_attempts가 겹치지 않음).
     * 같은 대상의 대기·진행 중 작업이 있으면 active_key UNIQUE에 걸려 DuplicateKeyException.
     */
    public int requeueFailed(long jobId, LocalDateTime nowUtc) {
        return jdbc.update("""
                UPDATE jobs SET status = 'PENDING', max_attempts = attempts + 3, available_at = :now,
                                worker_id = NULL, locked_at = NULL, heartbeat_at = NULL, finished_at = NULL
                WHERE id = :id AND status = 'FAILED'
                """, Map.of("id", jobId, "now", nowUtc));
    }

    /** 작업 요약 (화면 표시용) */
    public record JobSummary(JobType type, JobStatus status, String lastError) {
    }

    /** 스케줄러가 다룰 작업의 대상 */
    public record JobTarget(long id, JobType type, long bookId, Long pageId, Long imageId) {
    }

    /** 다른 책으로 다시 등록할 대기·진행 중 작업 (payload는 JSON 문자열 그대로, 없으면 null) */
    public record ActiveJob(long id, JobType type, Long imageId, String payloadJson) {
    }
}
