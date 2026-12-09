package com.dayseye.server.support;

import com.dayseye.server.TestcontainersConfiguration;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;

/**
 * 임시 워커: AI 워커(Python, 별도 저장소)가 지킬 작업 큐 계약(docs/worker/작업_큐_계약.md)을 그대로 따른다.
 * 실제 OCR·교열 대신 정해진 문구를 결과로 쓴다. 5단계 흐름 확인과 계약 테스트에 쓴다.
 *
 * 계약 요약
 * - 선점: 대기 작업 하나를 FOR UPDATE SKIP LOCKED로 잡아 RUNNING, attempts+1, job_attempts 1행 (attempt_no = 새 attempts)
 * - 하트비트·완료·실패 보고는 모두 "status=RUNNING AND worker_id=나 AND attempts=선점한 번호"일 때만 반영 (아니면 버림)
 * - 완료 보고는 결과 저장·페이지 상태·다음 작업 등록·작업 DONE을 한 트랜잭션에서. 잠금 순서는 pages → jobs
 * - DB 시각은 UTC (UTC_TIMESTAMP())
 */
public class FakeWorker {

    private final JdbcTemplate jdbc;
    private final TransactionTemplate tx;
    private final S3Client s3;
    private final String workerId;
    private final long bookId;

    /**
     * @param bookId 테스트끼리 같은 DB를 쓰므로 이 책의 작업만 가져간다 (실제 워커에는 없는 조건)
     */
    public FakeWorker(JdbcTemplate jdbc, TransactionTemplate tx, S3Client s3, String workerId, long bookId) {
        this.jdbc = jdbc;
        this.tx = tx;
        this.s3 = s3;
        this.workerId = workerId;
        this.bookId = bookId;
    }

    /** 선점한 작업. attemptNo는 완료·실패 보고 때 내 작업인지 확인하는 번호 */
    public record Claimed(long jobId, long bookId, Long pageId, Long imageId, int attemptNo) {
    }

    /** 가장 오래된 대기 작업 하나를 선점한다 */
    public Optional<Claimed> claim(String type) {
        return Optional.ofNullable(tx.execute(status -> {
            List<Map<String, Object>> rows = jdbc.queryForList("""
                    SELECT id, book_id, page_id, image_id, attempts FROM jobs
                    WHERE type = ? AND status = 'PENDING' AND attempts < max_attempts AND available_at <= UTC_TIMESTAMP()
                      AND book_id = ?
                    ORDER BY created_at, id LIMIT 1
                    FOR UPDATE SKIP LOCKED
                    """, type, bookId);
            if (rows.isEmpty()) {
                return null;
            }
            Map<String, Object> row = rows.getFirst();
            long id = ((Number) row.get("id")).longValue();
            int attemptNo = ((Number) row.get("attempts")).intValue() + 1;
            jdbc.update("""
                    UPDATE jobs SET status = 'RUNNING', attempts = attempts + 1, worker_id = ?,
                                    locked_at = UTC_TIMESTAMP(), heartbeat_at = UTC_TIMESTAMP(),
                                    started_at = COALESCE(started_at, UTC_TIMESTAMP())
                    WHERE id = ?
                    """, workerId, id);
            jdbc.update("INSERT INTO job_attempts (job_id, attempt_no, worker_id, started_at) VALUES (?, ?, ?, UTC_TIMESTAMP())",
                    id, attemptNo, workerId);
            return new Claimed(id, ((Number) row.get("book_id")).longValue(), toLong(row.get("page_id")),
                    toLong(row.get("image_id")), attemptNo);
        }));
    }

    /** 하트비트. 0이면 내 작업이 아니게 됨 (취소·재선점) → 하던 일을 멈춘다 */
    public int heartbeat(Claimed job) {
        return jdbc.update("""
                UPDATE jobs SET heartbeat_at = UTC_TIMESTAMP()
                WHERE id = ? AND status = 'RUNNING' AND worker_id = ? AND attempts = ?
                """, job.jobId(), workerId, job.attemptNo());
    }

    /** OCR 완료: OCR 텍스트 저장 → 페이지 OCR_DONE·쪽번호 → 교열 작업 등록 → 작업 DONE (한 트랜잭션). 내 작업이 아니면 false */
    public boolean completeOcr(Claimed job, String text, String detectedPageNo) {
        return completePageJob(job, "OCR", text, "0.9500", "OCR_DONE", detectedPageNo, true, null);
    }

    /** OCR 완료 + 메타 파일(같은 키의 .json, 예: {"words": [["낱말", 0.62], ...]}) */
    public boolean completeOcr(Claimed job, String text, String detectedPageNo, String metaJson) {
        return completePageJob(job, "OCR", text, "0.9500", "OCR_DONE", detectedPageNo, true, metaJson);
    }

    /** 교열 완료: 교열 텍스트 저장 → 페이지 PROOF_DONE → 작업 DONE */
    public boolean completeProofread(Claimed job, String text) {
        return completePageJob(job, "PROOF", text, "0.9800", "PROOF_DONE", null, false, null);
    }

    /** 교열 완료 + 메타 파일 (예: {"marks": [{"pos": 2, "len": 1, "kind": "따옴표 짝이 안 맞음", "suggestion": "", "char": "‘"}]}) */
    public boolean completeProofread(Claimed job, String text, String metaJson) {
        return completePageJob(job, "PROOF", text, "0.9800", "PROOF_DONE", null, false, metaJson);
    }

    /** 실패 보고: 시도 이력을 FAILED로 닫고 작업을 대기로 되돌린다 (backoffSeconds 뒤에 다시 선점 가능) */
    public boolean fail(Claimed job, String error, int backoffSeconds) {
        Boolean done = tx.execute(status -> {
            if (!lockMine(job)) {
                return false;
            }
            jdbc.update("""
                    UPDATE job_attempts SET result = 'FAILED', error_message = ?, finished_at = UTC_TIMESTAMP()
                    WHERE job_id = ? AND attempt_no = ?
                    """, error, job.jobId(), job.attemptNo());
            jdbc.update("""
                    UPDATE jobs SET status = 'PENDING', worker_id = NULL, locked_at = NULL, heartbeat_at = NULL,
                                    available_at = UTC_TIMESTAMP() + INTERVAL ? SECOND, last_error = ?
                    WHERE id = ?
                    """, backoffSeconds, error, job.jobId());
            return true;
        });
        return Boolean.TRUE.equals(done);
    }

    /** 기본 메타데이터: 쪽 표시 1개, 확인이 필요한 본문 1개, 서지의 발행일은 확인 필요 */
    public static final String SAMPLE_METADATA = """
            {"biblio": {"title": "어린 왕자", "author": "생텍쥐페리", "publisher": "열린책들", "publishedDate": null,
                        "producedYear": 2026, "producer": "강서점자도서관", "needsCheck": ["publishedDate"]},
             "blocks": [
               {"id": "b1", "type": "page_mark", "level": null, "text": null, "pageNo": "1", "blank": false, "value": null,
                "needsCheck": false, "editedByHuman": false},
               {"id": "b2", "type": "paragraph", "level": null, "text": "여섯 살 적에", "pageNo": null, "blank": false,
                "value": null, "needsCheck": true, "editedByHuman": false}
             ]}
            """;

    /**
     * 메타데이터 완료: metadata/v{n}.json 저장 → metadata_versions(RULE) → 책 METADATA_REVIEW → 작업 DONE (한 트랜잭션).
     * 잠금 순서: books → jobs
     */
    public boolean completeMetadata(Claimed job, String documentJson) {
        Boolean done = tx.execute(status -> {
            jdbc.queryForMap("SELECT id FROM books WHERE id = ? FOR UPDATE", job.bookId());
            if (!lockMine(job)) {
                status.setRollbackOnly();
                return false;
            }
            int version = jdbc.queryForObject("SELECT COALESCE(MAX(version), 0) + 1 FROM metadata_versions WHERE book_id = ?",
                    Integer.class, job.bookId());
            String key = "books/" + job.bookId() + "/metadata/v" + version + ".json";
            s3.putObject(b -> b.bucket(TestcontainersConfiguration.S3_BUCKET).key(key).contentType("application/json"),
                    RequestBody.fromString(documentJson, StandardCharsets.UTF_8));
            jdbc.update("""
                    INSERT INTO metadata_versions (book_id, version, source, s3_key, job_id, created_at)
                    VALUES (?, ?, 'RULE', ?, ?, UTC_TIMESTAMP())
                    """, job.bookId(), version, key, job.jobId());
            jdbc.update("UPDATE books SET status = 'METADATA_REVIEW' WHERE id = ? AND status = 'METADATA_RUNNING'", job.bookId());
            finish(job, key);
            return true;
        });
        return Boolean.TRUE.equals(done);
    }

    /**
     * HWP 변환 완료: books/{id}/files/v{n}.hwpx 저장 → book_files → 책 FINAL_REVIEW → 변환 완료 알림 행(BUILD_DONE, PENDING) → 작업 DONE.
     * 메일은 서버(WorkerMailRelay)가 가져가 보낸다
     */
    public boolean completeHwp(Claimed job) {
        Boolean done = tx.execute(status -> {
            jdbc.queryForMap("SELECT id FROM books WHERE id = ? FOR UPDATE", job.bookId());
            if (!lockMine(job)) {
                status.setRollbackOnly();
                return false;
            }
            long metadataVersionId = jdbc.queryForObject(
                    "SELECT CAST(JSON_EXTRACT(payload, '$.metadataVersionId') AS UNSIGNED) FROM jobs WHERE id = ?", Long.class, job.jobId());
            int version = jdbc.queryForObject("SELECT COALESCE(MAX(version), 0) + 1 FROM book_files WHERE book_id = ?",
                    Integer.class, job.bookId());
            String key = "books/" + job.bookId() + "/files/v" + version + ".hwpx";
            s3.putObject(b -> b.bucket(TestcontainersConfiguration.S3_BUCKET).key(key).contentType("application/octet-stream"),
                    RequestBody.fromString("PK fake hwpx v" + version, StandardCharsets.UTF_8));
            jdbc.update("""
                    INSERT INTO book_files (book_id, version, metadata_version_id, format, s3_key, job_id, created_at)
                    VALUES (?, ?, ?, 'HWPX', ?, ?, UTC_TIMESTAMP())
                    """, job.bookId(), version, metadataVersionId, key, job.jobId());
            jdbc.update("UPDATE books SET status = 'FINAL_REVIEW' WHERE id = ? AND status = 'CONVERTING'", job.bookId());
            jdbc.update("""
                    INSERT INTO notification_logs (type, user_id, email, book_id, status)
                    SELECT 'BUILD_DONE', u.id, u.email, b.id, 'PENDING'
                    FROM books b JOIN projects p ON p.id = b.project_id JOIN users u ON u.id = p.owner_id
                    WHERE b.id = ? AND u.withdrawn_at IS NULL
                    """, job.bookId());
            finish(job, key);
            return true;
        });
        return Boolean.TRUE.equals(done);
    }

    private void finish(Claimed job, String resultKey) {
        jdbc.update("""
                UPDATE job_attempts SET result = 'SUCCESS', finished_at = UTC_TIMESTAMP()
                WHERE job_id = ? AND attempt_no = ?
                """, job.jobId(), job.attemptNo());
        jdbc.update("""
                UPDATE jobs SET status = 'DONE', finished_at = UTC_TIMESTAMP(), result_key = ?
                WHERE id = ? AND status = 'RUNNING' AND worker_id = ? AND attempts = ?
                """, resultKey, job.jobId(), workerId, job.attemptNo());
    }

    /** 대기 중인 OCR·교열을 모두 처리한다 (페이지 n쪽이면 "본문 n" 같은 문구) */
    public int processAllPageJobs() {
        int processed = 0;
        Optional<Claimed> job;
        while ((job = claim("OCR")).isPresent()) {
            Claimed c = job.get();
            completeOcr(c, "OCR 결과 (" + c.pageId() + ")", String.valueOf(seqOf(c.pageId())));
            processed++;
        }
        while ((job = claim("PROOFREAD")).isPresent()) {
            Claimed c = job.get();
            completeProofread(c, "교열 결과 (" + c.pageId() + ")");
            processed++;
        }
        return processed;
    }

    private boolean completePageJob(Claimed job, String kind, String text, String confidence, String nextStatus,
                                    String detectedPageNo, boolean enqueueProofread, String metaJson) {
        Boolean done = tx.execute(status -> {
            // 잠금 순서: pages → jobs (서버 API의 projects → books → pages → jobs와 같은 방향)
            List<Map<String, Object>> pages = jdbc.queryForList(
                    "SELECT id, book_id, current_image_id FROM pages WHERE id = ? FOR UPDATE", job.pageId());
            if (pages.isEmpty() || !lockMine(job) || !job.imageId().equals(toLong(pages.getFirst().get("current_image_id")))) {
                status.setRollbackOnly(); // 사진 삭제·작업 취소·재촬영
                return false;
            }
            long pageBookId = toLong(pages.getFirst().get("book_id")); // 사진 이동으로 작업을 받은 때와 다를 수 있다
            int version = jdbc.queryForObject("SELECT COALESCE(MAX(version), 0) + 1 FROM page_texts WHERE page_id = ?",
                    Integer.class, job.pageId());
            String key = "books/" + pageBookId + "/pages/" + job.pageId() + "/texts/v" + version + ".md";
            s3.putObject(b -> b.bucket(TestcontainersConfiguration.S3_BUCKET).key(key).contentType("text/markdown; charset=utf-8"),
                    RequestBody.fromString(text, StandardCharsets.UTF_8));
            String metaKey = null;
            if (metaJson != null) { // 워커와 같은 규칙: 메타는 md 키의 확장자만 .json으로
                metaKey = key.substring(0, key.length() - 3) + ".json";
                String k = metaKey;
                s3.putObject(b -> b.bucket(TestcontainersConfiguration.S3_BUCKET).key(k).contentType("application/json"),
                        RequestBody.fromString(metaJson, StandardCharsets.UTF_8));
            }
            jdbc.update("""
                    INSERT INTO page_texts (page_id, version, kind, image_id, md_key, meta_key, confidence, job_id, created_at)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?, UTC_TIMESTAMP())
                    """, job.pageId(), version, kind, job.imageId(), key, metaKey, new java.math.BigDecimal(confidence), job.jobId());
            if (detectedPageNo != null) {
                jdbc.update("UPDATE pages SET status = ?, detected_page_no = ? WHERE id = ?", nextStatus, detectedPageNo, job.pageId());
            } else {
                jdbc.update("UPDATE pages SET status = ? WHERE id = ?", nextStatus, job.pageId());
            }
            if (enqueueProofread) {
                jdbc.update("""
                        INSERT INTO jobs (type, book_id, page_id, image_id, payload)
                        VALUES ('PROOFREAD', ?, ?, ?, JSON_OBJECT('textVersion', ?))
                        """, pageBookId, job.pageId(), job.imageId(), version);
            }
            jdbc.update("""
                    UPDATE job_attempts SET result = 'SUCCESS', finished_at = UTC_TIMESTAMP()
                    WHERE job_id = ? AND attempt_no = ?
                    """, job.jobId(), job.attemptNo());
            jdbc.update("""
                    UPDATE jobs SET status = 'DONE', finished_at = UTC_TIMESTAMP(), result_key = ?
                    WHERE id = ? AND status = 'RUNNING' AND worker_id = ? AND attempts = ?
                    """, key, job.jobId(), workerId, job.attemptNo());
            return true;
        });
        return Boolean.TRUE.equals(done);
    }

    /** 아직 내 작업인지 확인하며 잠근다 (취소됐거나 다른 시도로 넘어갔으면 false) */
    private boolean lockMine(Claimed job) {
        return !jdbc.queryForList("""
                SELECT id FROM jobs WHERE id = ? AND status = 'RUNNING' AND worker_id = ? AND attempts = ? FOR UPDATE
                """, Long.class, job.jobId(), workerId, job.attemptNo()).isEmpty();
    }

    private int seqOf(long pageId) {
        return jdbc.queryForObject("SELECT seq FROM pages WHERE id = ?", Integer.class, pageId);
    }

    private static Long toLong(Object value) {
        return value == null ? null : ((Number) value).longValue();
    }
}
