package com.dayseye.server.page;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.dayseye.server.IntegrationTest;
import com.dayseye.server.TestcontainersConfiguration;
import com.dayseye.server.support.ApiAssertions;
import com.dayseye.server.support.ApiClient;
import com.dayseye.server.support.FakeWorker;
import com.dayseye.server.support.TestPages;
import com.dayseye.server.support.TestProjects;
import com.dayseye.server.support.TestProjects.LoggedIn;
import com.dayseye.server.user.domain.UserRole;
import java.net.http.HttpResponse;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.env.Environment;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.NoSuchKeyException;
import tools.jackson.databind.JsonNode;

/** 사진 이동(POST /pages/{id}/move)·삭제(DELETE /pages/{id}): 순번 정리, 작업 처리, 권한·단계 규칙 */
@IntegrationTest
class PageMoveDeleteApiTest {

    @Autowired
    Environment environment;
    @Autowired
    JdbcTemplate jdbc;
    @Autowired
    S3Client s3Client;
    @Autowired
    PlatformTransactionManager transactionManager;

    ApiClient api;
    LoggedIn owner;
    long source;
    long target;

    @BeforeEach
    void setUp() {
        TestPages.ensureBucket(s3Client);
        api = new ApiClient(environment);
        owner = TestProjects.user(api, jdbc, UserRole.PRODUCER);
        source = TestProjects.book(api, owner, "원래 책");
        target = TestProjects.book(api, owner, "받을 책");
    }

    // ───────── 사진 이동 ─────────

    @Test
    void 이동하면_받을_책_맨_뒤로_가고_원래_책의_뒤_순번이_당겨진다() {
        long p1 = upload(source, 1);
        long p2 = upload(source, 2);
        long p3 = upload(source, 3);
        upload(target, 1);
        upload(target, 2);
        new FakeWorker(jdbc, new TransactionTemplate(transactionManager), s3Client, "w", source).processAllPageJobs();

        HttpResponse<String> response = move(p2, target);

        assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
        JsonNode body = ApiClient.json(response);
        assertThat(body.get("id").asLong()).isEqualTo(p2);
        assertThat(body.get("seq").asInt()).isEqualTo(3);
        assertThat(body.get("status").asString()).isEqualTo("PROOF_DONE");
        assertThat(seqs(source)).containsExactly(Map.entry(p1, 1), Map.entry(p3, 2));
        assertThat(jdbc.queryForObject("SELECT book_id FROM pages WHERE id = ?", Long.class, p2)).isEqualTo(target);
        // 끝난 작업 기록·텍스트 이력도 따라간다
        assertThat(jdbc.queryForList("SELECT DISTINCT book_id FROM jobs WHERE page_id = ?", Long.class, p2)).containsExactly(target);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM page_texts WHERE page_id = ?", Integer.class, p2)).isEqualTo(2);
    }

    @Test
    void 처리_중인_작업은_취소하고_받을_책으로_다시_등록한다() {
        long pageId = upload(source, 1);
        FakeWorker oldWorker = new FakeWorker(jdbc, new TransactionTemplate(transactionManager), s3Client, "old", source);
        FakeWorker.Claimed running = oldWorker.claim("OCR").orElseThrow();

        assertThat(move(pageId, target).statusCode()).isEqualTo(200);

        // 늦게 온 완료 보고는 버려지고, 받을 책의 새 작업이 처음부터 처리된다
        assertThat(oldWorker.completeOcr(running, "늦은 결과", "1")).isFalse();
        List<Map<String, Object>> jobs = jdbc.queryForList(
                "SELECT book_id, status, image_id, payload FROM jobs WHERE page_id = ? ORDER BY id", pageId);
        assertThat(jobs).hasSize(2);
        assertThat(jobs.get(0)).containsEntry("book_id", target).containsEntry("status", "CANCELED");
        assertThat(jobs.get(1)).containsEntry("book_id", target).containsEntry("status", "PENDING");
        assertThat(jobs.get(1).get("payload").toString()).isEqualTo(jobs.get(0).get("payload").toString());
        assertThat(jdbc.queryForObject("SELECT result FROM job_attempts WHERE job_id = ?", String.class, running.jobId()))
                .isEqualTo("CANCELED");

        FakeWorker newWorker = new FakeWorker(jdbc, new TransactionTemplate(transactionManager), s3Client, "new", target);
        assertThat(newWorker.processAllPageJobs()).isEqualTo(2);
        assertThat(jdbc.queryForObject("SELECT status FROM pages WHERE id = ?", String.class, pageId)).isEqualTo("PROOF_DONE");
    }

    @Test
    void 비어_있는_책으로_옮기면_1번이_된다() {
        long pageId = upload(source, 1);

        JsonNode body = ApiClient.json(move(pageId, target));

        assertThat(body.get("seq").asInt()).isEqualTo(1);
        assertThat(seqs(source)).isEmpty();
    }

    @Test
    void 같은_책이거나_입력이_틀리면_400() {
        long pageId = upload(source, 1);

        HttpResponse<String> same = move(pageId, source);
        HttpResponse<String> missing = api.send("POST", TestPages.pagePath(pageId) + "/move", "{}", owner.accessToken());
        HttpResponse<String> unknown = api.send("POST", TestPages.pagePath(pageId) + "/move",
                ApiClient.body(Map.of("targetBookId", target, "seq", 1)), owner.accessToken());

        ApiAssertions.assertError(same, 400, "INVALID_INPUT");
        assertThat(ApiClient.json(same).get("fields").get(0).get("field").asString()).isEqualTo("targetBookId");
        ApiAssertions.assertError(missing, 400, "INVALID_INPUT");
        ApiAssertions.assertError(unknown, 400, "INVALID_INPUT");
    }

    @Test
    void 남의_책으로는_못_옮기고_없는_책은_404() {
        long pageId = upload(source, 1);
        LoggedIn other = TestProjects.user(api, jdbc, UserRole.PRODUCER);
        long othersBook = TestProjects.book(api, other, "남의 책");

        ApiAssertions.assertError(move(pageId, othersBook), 403, "FORBIDDEN");
        ApiAssertions.assertError(move(pageId, 999_999_999L), 404, "BOOK_NOT_FOUND");
        ApiAssertions.assertError(api.send("POST", TestPages.pagePath(pageId) + "/move",
                ApiClient.body(Map.of("targetBookId", othersBook)), other.accessToken()), 403, "FORBIDDEN");
        ApiAssertions.assertError(move(999_999_999L, target), 404, "PAGE_NOT_FOUND");
        assertThat(jdbc.queryForObject("SELECT book_id FROM pages WHERE id = ?", Long.class, pageId)).isEqualTo(source);
    }

    @Test
    void 두_책_중_하나라도_촬영_단계가_아니면_409() {
        long pageId = upload(source, 1);
        TestProjects.setStatus(jdbc, target, "METADATA_REVIEW");

        ApiAssertions.assertError(move(pageId, target), 409, "INVALID_STATE");

        TestProjects.setStatus(jdbc, target, "CAPTURING");
        TestProjects.setStatus(jdbc, source, "METADATA_RUNNING");
        ApiAssertions.assertError(move(pageId, target), 409, "INVALID_STATE");
    }

    // ───────── 사진 삭제 ─────────

    @Test
    void 삭제하면_사진_이력과_작업까지_지우고_뒤_순번을_당긴다() {
        long p1 = upload(source, 1);
        long p2 = upload(source, 2);
        long p3 = upload(source, 3);
        FakeWorker worker = new FakeWorker(jdbc, new TransactionTemplate(transactionManager), s3Client, "w", source);
        worker.processAllPageJobs();
        assertThat(TestPages.replace(api, owner.accessToken(), p2, TestPages.jpeg(120, 160)).statusCode()).isEqualTo(200);
        List<String> keys = jdbc.queryForList("SELECT image_key FROM page_images WHERE page_id = ?", String.class, p2);
        assertThat(keys).hasSize(2);

        HttpResponse<String> response = api.send("DELETE", TestPages.pagePath(p2), null, owner.accessToken());

        assertThat(response.statusCode()).as(response.body()).isEqualTo(204);
        assertThat(seqs(source)).containsExactly(Map.entry(p1, 1), Map.entry(p3, 2));
        for (String table : List.of("pages WHERE id", "page_images WHERE page_id", "page_texts WHERE page_id", "jobs WHERE page_id")) {
            assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM " + table + " = ?", Integer.class, p2)).as(table).isZero();
        }
        for (String key : keys) {
            assertThatThrownBy(() -> s3Client.headObject(b -> b.bucket(TestcontainersConfiguration.S3_BUCKET).key(key)))
                    .isInstanceOf(NoSuchKeyException.class);
        }
        ApiAssertions.assertError(api.get(TestPages.pagePath(p2), owner.accessToken()), 404, "PAGE_NOT_FOUND");
    }

    @Test
    void 처리_중에_지우면_워커의_늦은_보고는_버려진다() {
        long pageId = upload(source, 1);
        FakeWorker worker = new FakeWorker(jdbc, new TransactionTemplate(transactionManager), s3Client, "w", source);
        FakeWorker.Claimed running = worker.claim("OCR").orElseThrow();

        assertThat(api.send("DELETE", TestPages.pagePath(pageId), null, owner.accessToken()).statusCode()).isEqualTo(204);

        assertThat(worker.heartbeat(running)).isZero();
        assertThat(worker.completeOcr(running, "늦은 결과", "1")).isFalse();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM job_attempts WHERE job_id = ?", Integer.class, running.jobId())).isZero();
    }

    @Test
    void 삭제는_주인만_촬영_단계에서만() {
        long pageId = upload(source, 1);
        LoggedIn other = TestProjects.user(api, jdbc, UserRole.PRODUCER);

        ApiAssertions.assertError(api.send("DELETE", TestPages.pagePath(pageId), null, other.accessToken()), 403, "FORBIDDEN");
        TestProjects.setStatus(jdbc, source, "METADATA_RUNNING");
        ApiAssertions.assertError(api.send("DELETE", TestPages.pagePath(pageId), null, owner.accessToken()), 409, "INVALID_STATE");
        ApiAssertions.assertError(api.send("DELETE", TestPages.pagePath(999_999_999L), null, owner.accessToken()), 404, "PAGE_NOT_FOUND");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM pages WHERE id = ?", Integer.class, pageId)).isEqualTo(1);
    }

    private long upload(long bookId, int seq) {
        return TestPages.uploadOk(api, owner, bookId, seq).get("id").asLong();
    }

    private HttpResponse<String> move(long pageId, long targetBookId) {
        return api.send("POST", TestPages.pagePath(pageId) + "/move", ApiClient.body(Map.of("targetBookId", targetBookId)),
                owner.accessToken());
    }

    /** 책의 [페이지 id → 순번] (순번 순) */
    private List<Map.Entry<Long, Integer>> seqs(long bookId) {
        return jdbc.query("SELECT id, seq FROM pages WHERE book_id = ? ORDER BY seq",
                (rs, i) -> Map.entry(rs.getLong("id"), rs.getInt("seq")), bookId);
    }
}
