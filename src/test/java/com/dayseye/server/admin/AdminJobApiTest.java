package com.dayseye.server.admin;

import static org.assertj.core.api.Assertions.assertThat;

import com.dayseye.server.IntegrationTest;
import com.dayseye.server.support.ApiAssertions;
import com.dayseye.server.support.ApiClient;
import com.dayseye.server.support.FakeWorker;
import com.dayseye.server.support.FakeWorker.Claimed;
import com.dayseye.server.support.TestPages;
import com.dayseye.server.support.TestProjects;
import com.dayseye.server.support.TestProjects.LoggedIn;
import com.dayseye.server.user.domain.UserRole;
import java.net.http.HttpResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.env.Environment;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import software.amazon.awssdk.services.s3.S3Client;
import tools.jackson.databind.JsonNode;

/** 관리자 작업 API: 목록(거르기·시도 이력), 재처리 조건(아직 그 작업을 기다리는지), 전체 현황 */
@IntegrationTest
class AdminJobApiTest {

    private static final String JOBS = "/api/v1/admin/jobs";

    @Autowired
    Environment environment;
    @Autowired
    JdbcTemplate jdbc;
    @Autowired
    S3Client s3Client;
    @Autowired
    PlatformTransactionManager transactionManager;

    ApiClient api;
    LoggedIn admin;
    LoggedIn owner;
    long projectId;
    FakeWorker worker;

    @BeforeEach
    void setUp() {
        TestPages.ensureBucket(s3Client);
        api = new ApiClient(environment);
        admin = TestProjects.user(api, jdbc, UserRole.ADMIN);
        owner = TestProjects.user(api, jdbc, UserRole.PRODUCER);
        projectId = TestProjects.create(api, owner, "관리");
        worker = new FakeWorker(jdbc, new TransactionTemplate(transactionManager), s3Client, "fake-admin", projectId);
    }

    @Test
    void 작업_목록은_조건으로_거르고_시도_이력을_함께_준다() {
        TestPages.uploadOk(api, owner, projectId, 1);
        long jobId = failOcrThreeTimes();

        JsonNode page = ApiClient.json(api.get(JOBS + "?status=FAILED&type=OCR&projectId=" + projectId, admin.accessToken()));

        assertThat(page.get("totalCount").asLong()).isEqualTo(1);
        JsonNode job = page.get("items").get(0);
        assertThat(job.get("id").asLong()).isEqualTo(jobId);
        assertThat(job.get("projectName").asString()).isEqualTo("관리");
        assertThat(job.get("pageSeq").asInt()).isEqualTo(1);
        assertThat(job.get("attempts").asInt()).isEqualTo(3);
        assertThat(job.get("lastError").asString()).isEqualTo("OCR 오류");
        assertThat(job.get("history")).hasSize(3);
        assertThat(job.get("history").get(0).get("attemptNo").asInt()).isEqualTo(1);
        assertThat(job.get("history").get(0).get("result").asString()).isEqualTo("FAILED");
        assertThat(job.get("history").get(0).get("workerId").asString()).isEqualTo("fake-admin");
        assertThat(ApiClient.json(api.get(JOBS + "?status=DONE&projectId=" + projectId, admin.accessToken())).get("items")).isEmpty();
        ApiAssertions.assertError(api.get(JOBS, owner.accessToken()), 403, "FORBIDDEN");
        ApiAssertions.assertError(api.get(JOBS + "?status=LOST", admin.accessToken()), 400, "INVALID_INPUT");
    }

    @Test
    void 실패한_OCR을_재처리하면_시도_번호가_이어진다() {
        long pageId = TestPages.uploadOk(api, owner, projectId, 1).get("id").asLong();
        long jobId = failOcrThreeTimes();

        HttpResponse<String> response = api.send("POST", JOBS + "/" + jobId + "/retry", null, admin.accessToken());

        assertThat(response.statusCode()).as(response.body()).isEqualTo(202);
        JsonNode job = ApiClient.json(response);
        assertThat(job.get("status").asString()).isEqualTo("PENDING");
        assertThat(job.get("maxAttempts").asInt()).isEqualTo(6);
        assertThat(job.get("finishedAt").isNull()).isTrue();
        Claimed again = worker.claim("OCR").orElseThrow();
        assertThat(again.attemptNo()).isEqualTo(4);
        assertThat(worker.completeOcr(again, "다시 해서 성공", "1")).isTrue();
        assertThat(jdbc.queryForObject("SELECT status FROM pages WHERE id = ?", String.class, pageId)).isEqualTo("OCR_DONE");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM job_attempts WHERE job_id = ?", Integer.class, jobId)).isEqualTo(4);
    }

    @Test
    void 재처리는_실패한_작업만_대상이_아직_기다릴_때만() {
        long pageId = TestPages.uploadOk(api, owner, projectId, 1).get("id").asLong();
        long pendingJob = jdbc.queryForObject("SELECT id FROM jobs WHERE page_id = ?", Long.class, pageId);
        JsonNode notFailed = ApiAssertions.assertError(retry(pendingJob), 409, "JOB_NOT_RETRYABLE");
        assertThat(notFailed.get("fields").get(0).get("field").asString()).isEqualTo("jobId");

        long failed = failOcrThreeTimes();
        TestPages.replace(api, owner.accessToken(), pageId, TestPages.jpeg(60, 60));
        assertThat(ApiAssertions.assertError(retry(failed), 409, "JOB_NOT_RETRYABLE").get("fields").get(0).get("reason").asString())
                .contains("재촬영");

        long hwp = TestProjects.insertBookJob(jdbc, projectId, "HWP_EXPORT", "FAILED", "변환 오류", 0);
        ApiAssertions.assertError(retry(hwp), 409, "JOB_NOT_RETRYABLE");
        ApiAssertions.assertError(retry(999_999), 404, "JOB_NOT_FOUND");
    }

    @Test
    void 메타데이터_재처리는_METADATA_RUNNING일_때만_같은_대상이_진행_중이면_409() {
        long failed = TestProjects.insertBookJob(jdbc, projectId, "METADATA", "FAILED", "규칙 오류", 0);
        ApiAssertions.assertError(retry(failed), 409, "JOB_NOT_RETRYABLE");

        TestProjects.setStatus(jdbc, projectId, "METADATA_RUNNING");
        TestProjects.insertBookJob(jdbc, projectId, "METADATA", "PENDING", null, 1);
        ApiAssertions.assertError(retry(failed), 409, "JOB_IN_PROGRESS");

        jdbc.update("UPDATE jobs SET status = 'CANCELED' WHERE project_id = ? AND status = 'PENDING'", projectId);
        assertThat(retry(failed).statusCode()).isEqualTo(202);
    }

    @Test
    void 삭제된_프로젝트의_작업은_목록에_없고_재처리는_404() {
        TestPages.uploadOk(api, owner, projectId, 1);
        long failed = failOcrThreeTimes();
        assertThat(api.send("DELETE", TestProjects.PROJECTS + "/" + projectId, null, owner.accessToken()).statusCode()).isEqualTo(204);

        assertThat(ApiClient.json(api.get(JOBS + "?projectId=" + projectId, admin.accessToken())).get("totalCount").asLong()).isZero();
        ApiAssertions.assertError(retry(failed), 404, "JOB_NOT_FOUND");
    }

    @Test
    void 전체_현황은_삭제된_프로젝트를_세지_않는다() {
        TestPages.uploadOk(api, owner, projectId, 1);
        TestPages.uploadOk(api, owner, projectId, 2);
        JsonNode before = ApiClient.json(api.get("/api/v1/admin/stats", admin.accessToken()));

        api.send("DELETE", TestProjects.PROJECTS + "/" + projectId, null, owner.accessToken());
        JsonNode after = ApiClient.json(api.get("/api/v1/admin/stats", admin.accessToken()));

        assertThat(before.get("projectsByStatus").get("CAPTURING").asLong()).isPositive();
        assertThat(after.get("totalPages").asLong()).isEqualTo(before.get("totalPages").asLong() - 2);
        assertThat(after.get("projectsByStatus").get("CAPTURING").asLong())
                .isEqualTo(before.get("projectsByStatus").get("CAPTURING").asLong() - 1);
        assertThat(after.get("users").get("approved").asLong()).isPositive();
        assertThat(after.get("jobsByStatus").has("CANCELED")).isTrue();
        assertThat(after.get("generatedAt").asString()).endsWith("+09:00");
        ApiAssertions.assertError(api.get("/api/v1/admin/stats", owner.accessToken()), 403, "FORBIDDEN");
    }

    /** 이 프로젝트의 OCR 작업 하나를 3번 실패시키고 스케줄러 대신 FAILED로 확정한다 */
    private long failOcrThreeTimes() {
        long jobId = 0;
        for (int i = 0; i < 3; i++) {
            Claimed claimed = worker.claim("OCR").orElseThrow();
            jobId = claimed.jobId();
            worker.fail(claimed, "OCR 오류", 0);
        }
        jdbc.update("UPDATE jobs SET status = 'FAILED', finished_at = UTC_TIMESTAMP() WHERE id = ?", jobId);
        return jobId;
    }

    private HttpResponse<String> retry(long jobId) {
        return api.send("POST", JOBS + "/" + jobId + "/retry", null, admin.accessToken());
    }
}
