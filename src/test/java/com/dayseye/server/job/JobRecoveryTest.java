package com.dayseye.server.job;

import static org.assertj.core.api.Assertions.assertThat;

import com.dayseye.server.IntegrationTest;
import com.dayseye.server.job.service.JobRecoveryScheduler;
import com.dayseye.server.notification.service.MailMessage;
import com.dayseye.server.support.ApiAssertions;
import com.dayseye.server.support.ApiClient;
import com.dayseye.server.support.FakeMailGateway;
import com.dayseye.server.support.FakeWorker;
import com.dayseye.server.support.FakeWorker.Claimed;
import com.dayseye.server.support.TestPages;
import com.dayseye.server.support.TestProjects;
import com.dayseye.server.support.TestProjects.LoggedIn;
import com.dayseye.server.user.domain.UserRole;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.env.Environment;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import software.amazon.awssdk.services.s3.S3Client;
import tools.jackson.databind.JsonNode;

/**
 * 작업 큐: 복구 스케줄러(하트비트 끊김 → 다시 대기, 시도 소진 → FAILED + 후처리 + 실패 메일)와
 * 워커 계약(취소·재선점된 작업의 늦은 완료 보고는 버려짐).
 */
@IntegrationTest
class JobRecoveryTest {

    @Autowired
    Environment environment;
    @Autowired
    JdbcTemplate jdbc;
    @Autowired
    S3Client s3Client;
    @Autowired
    PlatformTransactionManager transactionManager;
    @Autowired
    JobRecoveryScheduler scheduler;
    @Autowired
    FakeMailGateway mailGateway;

    ApiClient api;
    LoggedIn owner;
    long projectId;
    FakeWorker worker;

    @BeforeEach
    void setUp() {
        TestPages.ensureBucket(s3Client);
        api = new ApiClient(environment);
        owner = TestProjects.user(api, jdbc, UserRole.PRODUCER);
        projectId = TestProjects.create(api, owner, "복구");
        worker = new FakeWorker(jdbc, new TransactionTemplate(transactionManager), s3Client, "fake-recovery", projectId);
    }

    @Test
    void 하트비트가_끊긴_작업은_다시_대기로_돌리고_늦은_완료_보고는_버린다() {
        long pageId = TestPages.uploadOk(api, owner, projectId, 1).get("id").asLong();
        Claimed stuck = worker.claim("OCR").orElseThrow();
        jdbc.update("UPDATE jobs SET heartbeat_at = UTC_TIMESTAMP() - INTERVAL 10 MINUTE WHERE id = ?", stuck.jobId());

        scheduler.recoverOnce();

        assertThat(jdbc.queryForMap("SELECT status, worker_id, attempts, last_error FROM jobs WHERE id = ?", stuck.jobId()))
                .containsEntry("status", "PENDING").containsEntry("worker_id", null).containsEntry("attempts", 1);
        assertThat(jdbc.queryForObject("SELECT last_error FROM jobs WHERE id = ?", String.class, stuck.jobId())).contains("하트비트");
        assertThat(jdbc.queryForObject("SELECT result FROM job_attempts WHERE job_id = ? AND attempt_no = 1", String.class,
                stuck.jobId())).isEqualTo("TIMEOUT");
        assertThat(worker.completeOcr(stuck, "늦은 결과", "1")).isFalse();
        assertThat(worker.heartbeat(stuck)).isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM page_texts WHERE page_id = ?", Integer.class, pageId)).isZero();

        // 같은 워커가 다시 선점하면 시도 번호 2. 이전 시도(1)의 보고는 여전히 버려진다
        Claimed again = worker.claim("OCR").orElseThrow();
        assertThat(again.attemptNo()).isEqualTo(2);
        assertThat(worker.completeOcr(stuck, "좀비 결과", "1")).isFalse();
        assertThat(worker.completeOcr(again, "정상 결과", "1")).isTrue();
        assertThat(jdbc.queryForObject("SELECT status FROM pages WHERE id = ?", String.class, pageId)).isEqualTo("OCR_DONE");
    }

    @Test
    void 재촬영으로_취소된_작업의_완료_보고는_버린다() {
        long pageId = TestPages.uploadOk(api, owner, projectId, 1).get("id").asLong();
        Claimed running = worker.claim("OCR").orElseThrow();

        TestPages.replace(api, owner.accessToken(), pageId, TestPages.jpeg(80, 80));

        assertThat(worker.heartbeat(running)).isZero();
        assertThat(worker.completeOcr(running, "예전 사진의 결과", "1")).isFalse();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM page_texts WHERE page_id = ?", Integer.class, pageId)).isZero();
        assertThat(jdbc.queryForObject("SELECT status FROM pages WHERE id = ?", String.class, pageId)).isEqualTo("UPLOADED");
    }

    @Test
    void 시도를_다_쓴_OCR은_FAILED로_확정하고_주인과_관리자에게_메일을_한_통씩_보낸다() {
        long page1 = TestPages.uploadOk(api, owner, projectId, 1).get("id").asLong();
        long page2 = TestPages.uploadOk(api, owner, projectId, 2).get("id").asLong();
        exhaust("OCR", "OCR API 응답 없음", 2);
        jdbc.update("UPDATE pages SET updated_at = UTC_TIMESTAMP() - INTERVAL 1 HOUR WHERE project_id = ?", projectId);

        scheduler.recoverOnce();

        assertThat(jdbc.queryForList("SELECT status FROM jobs WHERE project_id = ? AND type = 'OCR'", String.class, projectId))
                .containsOnly("FAILED");
        LocalDateTime touched = jdbc.queryForObject("SELECT updated_at FROM pages WHERE id = ?", LocalDateTime.class, page1);
        assertThat(touched).isAfter(LocalDateTime.now(java.time.ZoneOffset.UTC).minusMinutes(5));
        JsonNode detail = ApiClient.json(api.get(TestPages.pagePath(page2), owner.accessToken()));
        assertThat(detail.get("status").asString()).isEqualTo("UPLOADED");
        assertThat(detail.get("processing").get("type").asString()).isEqualTo("OCR");
        assertThat(detail.get("processing").get("status").asString()).isEqualTo("FAILED");
        assertThat(detail.get("processing").get("lastError").asString()).isEqualTo("OCR API 응답 없음");

        String ownerEmail = emailOf(owner.userId());
        ApiAssertions.eventually(() -> mailGateway.sentTo(ownerEmail).size() == 1);
        MailMessage mail = mailGateway.sentTo(ownerEmail).getFirst();
        assertThat(mail.subject()).contains("작업 실패").contains("복구");
        assertThat(mail.body()).contains("글자 인식(OCR) 2건").contains("순번 1, 2").contains("OCR API 응답 없음");
        String adminEmail = jdbc.queryForObject(
                "SELECT email FROM users WHERE role = 'ADMIN' AND approval_status = 'APPROVED' ORDER BY id LIMIT 1", String.class);
        ApiAssertions.eventually(() -> mailGateway.sentTo(adminEmail).stream().anyMatch(m -> m.subject().contains("복구")));
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM notification_logs WHERE project_id = ? AND type = 'JOB_FAILED' AND user_id = ?",
                Integer.class, projectId, owner.userId())).isEqualTo(1);
    }

    @Test
    void 교열을_다_쓰면_OCR_결과를_넘겨_검수_대기로_만들고_메일은_보내지_않는다() {
        long pageId = TestPages.uploadOk(api, owner, projectId, 1).get("id").asLong();
        worker.completeOcr(worker.claim("OCR").orElseThrow(), "OCR 본문", "1");
        exhaust("PROOFREAD", "LLM 시간 초과", 1);

        scheduler.recoverOnce();

        JsonNode detail = ApiClient.json(api.get(TestPages.pagePath(pageId), owner.accessToken()));
        assertThat(detail.get("status").asString()).isEqualTo("PROOF_DONE");
        assertThat(detail.get("proofSkipped").asBoolean()).isTrue();
        assertThat(detail.get("proofText").isNull()).isTrue();
        assertThat(detail.get("latestText").get("kind").asString()).isEqualTo("OCR");
        assertThat(detail.get("processing").get("status").asString()).isEqualTo("FAILED");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM notification_logs WHERE project_id = ? AND type = 'JOB_FAILED'",
                Integer.class, projectId)).isZero();
        // 넘긴 OCR 결과로 판정할 수 있다
        assertThat(api.send("POST", TestPages.pagePath(pageId) + "/review", "{\"result\":\"O\"}", owner.accessToken()).statusCode())
                .isEqualTo(200);
    }

    @Test
    void 변환_실패는_프로젝트를_METADATA_REVIEW로_되돌리고_메타데이터_실패는_그대로_둔다() {
        TestProjects.setStatus(jdbc, projectId, "CONVERTING");
        long hwp = TestProjects.insertBookJob(jdbc, projectId, "HWP_EXPORT", "PENDING", "변환기 오류", 0);
        LoggedIn owner2 = TestProjects.user(api, jdbc, UserRole.PRODUCER);
        long project2 = TestProjects.create(api, owner2, "메타");
        TestProjects.setStatus(jdbc, project2, "METADATA_RUNNING");
        long meta = TestProjects.insertBookJob(jdbc, project2, "METADATA", "PENDING", "규칙 오류", 0);
        jdbc.update("UPDATE jobs SET attempts = max_attempts WHERE id IN (?, ?)", hwp, meta);

        scheduler.recoverOnce();

        assertThat(jdbc.queryForObject("SELECT status FROM projects WHERE id = ?", String.class, projectId)).isEqualTo("METADATA_REVIEW");
        JsonNode project = ApiClient.json(api.get(TestProjects.PROJECTS + "/" + projectId, owner.accessToken()));
        assertThat(project.get("currentJob").get("type").asString()).isEqualTo("HWP_EXPORT");
        assertThat(project.get("currentJob").get("status").asString()).isEqualTo("FAILED");
        assertThat(project.get("currentJob").get("lastError").asString()).isEqualTo("변환기 오류");
        assertThat(jdbc.queryForObject("SELECT status FROM projects WHERE id = ?", String.class, project2)).isEqualTo("METADATA_RUNNING");
        assertThat(jdbc.queryForObject("SELECT status FROM jobs WHERE id = ?", String.class, meta)).isEqualTo("FAILED");
    }

    @Test
    void 아직_시도가_남은_작업과_하트비트가_살아_있는_작업은_건드리지_않는다() {
        TestPages.uploadOk(api, owner, projectId, 1);
        TestPages.uploadOk(api, owner, projectId, 2);
        Claimed alive = worker.claim("OCR").orElseThrow();
        Claimed failedOnce = worker.claim("OCR").orElseThrow();
        worker.fail(failedOnce, "일시 오류", 0);

        scheduler.recoverOnce();

        assertThat(jdbc.queryForObject("SELECT status FROM jobs WHERE id = ?", String.class, alive.jobId())).isEqualTo("RUNNING");
        assertThat(jdbc.queryForMap("SELECT status, attempts FROM jobs WHERE id = ?", failedOnce.jobId()))
                .containsEntry("status", "PENDING").containsEntry("attempts", 1);
    }

    /** 대기 중인 그 종류 작업을 모두 선점 → 실패 보고를 시도 횟수(3번)만큼 반복 */
    private void exhaust(String type, String error, int count) {
        for (int attempt = 0; attempt < 3; attempt++) {
            List<Claimed> claimed = new java.util.ArrayList<>();
            for (int i = 0; i < count; i++) {
                claimed.add(worker.claim(type).orElseThrow());
            }
            claimed.forEach(c -> worker.fail(c, error, 0));
        }
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM jobs WHERE project_id = ? AND type = ? AND attempts = 3 AND status = 'PENDING'",
                Integer.class, projectId, type)).isEqualTo(count);
    }

    private String emailOf(long userId) {
        return jdbc.queryForObject("SELECT email FROM users WHERE id = ?", String.class, userId);
    }
}
