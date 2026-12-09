package com.dayseye.server.production;

import static org.assertj.core.api.Assertions.assertThat;

import com.dayseye.server.IntegrationTest;
import com.dayseye.server.support.ApiAssertions;
import com.dayseye.server.support.ApiClient;
import com.dayseye.server.support.FakeWorker;
import com.dayseye.server.support.TestPages;
import com.dayseye.server.support.TestProjects;
import com.dayseye.server.support.TestProjects.LoggedIn;
import com.dayseye.server.user.domain.UserRole;
import java.net.http.HttpResponse;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.env.Environment;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import software.amazon.awssdk.services.s3.S3Client;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

/** 제작 API: 검증 완료를 막는 조건, 메타데이터 처리 상태·입력 검사, 단계 규칙과 권한 */
@IntegrationTest
class ProductionApiTest {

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
    LoggedIn admin;
    long bookId;
    String base;
    FakeWorker worker;

    @BeforeEach
    void setUp() {
        TestPages.ensureBucket(s3Client);
        api = new ApiClient(environment);
        owner = TestProjects.user(api, jdbc, UserRole.PRODUCER);
        admin = TestProjects.user(api, jdbc, UserRole.ADMIN);
        bookId = TestProjects.book(api, owner, "제작");
        base = TestProjects.BOOKS + "/" + bookId;
        worker = new FakeWorker(jdbc, new TransactionTemplate(transactionManager), s3Client, "fake-production", bookId);
    }

    @Test
    void 페이지가_없으면_검증_완료를_막는다() {
        JsonNode body = ApiAssertions.assertError(post(owner, "/verify-complete", null), 409, "PAGES_NOT_VERIFIED");

        assertThat(body.get("blocking").get("noPages").asBoolean()).isTrue();
        assertThat(body.get("blocking").get("notVerified")).isEmpty();
        assertThat(body.get("blocking").get("missingSeqs")).isEmpty();
    }

    @Test
    void O_판정이_안_된_페이지_재촬영_대기_빈_순번을_모두_알려_준다() {
        long p1 = TestPages.uploadOk(api, owner, bookId, 1).get("id").asLong();
        long p2 = TestPages.uploadOk(api, owner, bookId, 2).get("id").asLong();
        long p5 = TestPages.uploadOk(api, owner, bookId, 5).get("id").asLong();
        worker.processAllPageJobs();
        review(p1, "O");
        review(p2, "X_PHOTO");

        JsonNode blocking = ApiAssertions.assertError(post(owner, "/verify-complete", null), 409, "PAGES_NOT_VERIFIED").get("blocking");

        assertThat(blocking.get("noPages").asBoolean()).isFalse();
        assertThat(blocking.get("notVerified")).hasSize(1);
        assertThat(blocking.get("notVerified").get(0).get("pageId").asLong()).isEqualTo(p5);
        assertThat(blocking.get("notVerified").get(0).get("status").asString()).isEqualTo("PROOF_DONE");
        assertThat(blocking.get("retakeRequested").get(0).get("seq").asInt()).isEqualTo(2);
        assertThat(blocking.get("missingSeqs")).extracting(JsonNode::asInt).containsExactly(3, 4);
        assertThat(jdbc.queryForObject("SELECT status FROM books WHERE id = ?", String.class, bookId)).isEqualTo("CAPTURING");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM jobs WHERE book_id = ? AND type = 'METADATA'", Integer.class, bookId))
                .isZero();
    }

    @Test
    void 검증_완료는_주인만_촬영_단계에서만() {
        LoggedIn other = TestProjects.user(api, jdbc, UserRole.PRODUCER);

        ApiAssertions.assertError(post(other, "/verify-complete", null), 403, "FORBIDDEN");
        ApiAssertions.assertError(post(admin, "/verify-complete", null), 403, "FORBIDDEN");
        TestProjects.setStatus(jdbc, bookId, "METADATA_REVIEW");
        ApiAssertions.assertError(post(owner, "/verify-complete", null), 409, "INVALID_STATE");
    }

    @Test
    void 메타데이터_생성이_실패하면_FAILED와_사유를_보여_준다() {
        TestProjects.setStatus(jdbc, bookId, "METADATA_RUNNING");
        TestProjects.insertBookJob(jdbc, bookId, "METADATA", "FAILED", "규칙 엔진 오류", 0);

        JsonNode metadata = ApiClient.json(api.get(base + "/metadata", owner.accessToken()));

        assertThat(metadata.get("status").asString()).isEqualTo("FAILED");
        assertThat(metadata.get("job").get("status").asString()).isEqualTo("FAILED");
        assertThat(metadata.get("job").get("lastError").asString()).isEqualTo("규칙 엔진 오류");
        assertThat(metadata.get("version").isNull()).isTrue();
        assertThat(metadata.get("needsCheckCount").asInt()).isZero();
    }

    @Test
    void 메타데이터_수정_입력값_검사() {
        prepareMetadataReview();
        JsonNode document = ApiClient.json(api.get(base + "/metadata", owner.accessToken())).get("document");
        String duplicated = document.toString().replace("\"b2\"", "\"b1\"");
        String level7 = document.toString().replace("\"type\":\"page_mark\",\"level\":null", "\"type\":\"heading\",\"level\":7");
        JsonNode listTypeOnParagraph = document.deepCopy();
        ((ObjectNode) listTypeOnParagraph.get("blocks").get(1)).put("listType", "bullet");
        JsonNode tableWithoutRows = document.deepCopy();
        ((ObjectNode) tableWithoutRows.get("blocks").get(1)).put("type", "table");

        ApiAssertions.assertFieldError(put("{\"baseVersion\":1}"), "INVALID_INPUT", "document");
        ApiAssertions.assertFieldError(put("{\"baseVersion\":1,\"document\":" + duplicated + "}"), "INVALID_INPUT", "document.blocks");
        ApiAssertions.assertFieldError(put("{\"baseVersion\":1,\"document\":" + document + ",\"memo\":1}"), "INVALID_INPUT", "memo");
        ApiAssertions.assertError(put("{\"baseVersion\":1,\"document\":" + level7 + "}"), 400, "INVALID_INPUT");
        ApiAssertions.assertFieldError(put("{\"baseVersion\":1,\"document\":" + listTypeOnParagraph + "}"), "INVALID_INPUT", "document.blocks[1]");
        ApiAssertions.assertFieldError(put("{\"baseVersion\":1,\"document\":" + tableWithoutRows + "}"), "INVALID_INPUT", "document.blocks[1]");
        ApiAssertions.assertFieldError(put("{\"baseVersion\":0,\"document\":" + document + "}"), "INVALID_INPUT", "baseVersion");
    }

    @Test
    void 메타데이터_수정과_변환은_검토_단계에서만() {
        String body = "{\"baseVersion\":1,\"document\":{\"biblio\":{\"needsCheck\":[]},\"blocks\":[]}}";
        ApiAssertions.assertError(put(body), 409, "INVALID_STATE");
        ApiAssertions.assertError(post(owner, "/build", null), 409, "INVALID_STATE");

        TestProjects.setStatus(jdbc, bookId, "METADATA_REVIEW");
        ApiAssertions.assertError(post(owner, "/build", null), 409, "METADATA_NOT_READY");
        LoggedIn other = TestProjects.user(api, jdbc, UserRole.PRODUCER);
        ApiAssertions.assertError(post(other, "/build", null), 403, "FORBIDDEN");
        ApiAssertions.assertError(api.get(base + "/metadata", other.accessToken()), 403, "FORBIDDEN");
    }

    @Test
    void 최종_승인과_되돌리기는_주인만_최종_확인_단계에서만() {
        LoggedIn other = TestProjects.user(api, jdbc, UserRole.PRODUCER);
        ApiAssertions.assertError(post(owner, "/final-approve", Map.of("bookFileVersion", 1)), 409, "INVALID_STATE");
        ApiAssertions.assertError(post(owner, "/return", null), 409, "INVALID_STATE");
        ApiAssertions.assertFieldError(post(owner, "/final-approve", Map.of()), "INVALID_INPUT", "bookFileVersion");
        ApiAssertions.assertError(api.send("POST", TestProjects.BOOKS + "/999999/final-approve",
                ApiClient.body(Map.of("bookFileVersion", 1)), owner.accessToken()), 404, "BOOK_NOT_FOUND");

        TestProjects.setStatus(jdbc, bookId, "FINAL_REVIEW");
        ApiAssertions.assertError(post(other, "/final-approve", Map.of("bookFileVersion", 1)), 403, "FORBIDDEN");
        ApiAssertions.assertError(post(other, "/return", null), 403, "FORBIDDEN");
        ApiAssertions.assertError(post(admin, "/final-approve", Map.of("bookFileVersion", 1)), 403, "FORBIDDEN");
        ApiAssertions.assertError(post(admin, "/return", null), 403, "FORBIDDEN");

        // 되돌리기는 본문 없이, 메일 없이
        JsonNode returned = ApiClient.json(post(owner, "/return", null));
        assertThat(returned.get("status").asString()).isEqualTo("METADATA_REVIEW");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM notification_logs WHERE book_id = ? AND type = 'REVIEW_REQUEST'",
                Integer.class, bookId)).isZero();
    }

    @Test
    void 내보내기는_최종_승인_뒤에만() {
        ApiAssertions.assertError(api.get(base + "/export", owner.accessToken()), 409, "NOT_COMPLETED");

        TestProjects.setStatus(jdbc, bookId, "COMPLETED");
        ApiAssertions.assertError(api.get(base + "/export", owner.accessToken()), 404, "BOOK_FILE_NOT_FOUND");
        LoggedIn other = TestProjects.user(api, jdbc, UserRole.PRODUCER);
        ApiAssertions.assertError(api.get(base + "/export", other.accessToken()), 403, "FORBIDDEN");
    }

    /** 페이지 1쪽 O → 검증 완료 → 워커 메타데이터 v1 → METADATA_REVIEW */
    private void prepareMetadataReview() {
        long pageId = TestPages.uploadOk(api, owner, bookId, 1).get("id").asLong();
        worker.processAllPageJobs();
        review(pageId, "O");
        assertThat(post(owner, "/verify-complete", null).statusCode()).isEqualTo(202);
        worker.completeMetadata(worker.claim("METADATA").orElseThrow(), FakeWorker.SAMPLE_METADATA);
    }

    private void review(long pageId, String result) {
        assertThat(api.send("POST", TestPages.pagePath(pageId) + "/review", ApiClient.body(Map.of("result", result)),
                owner.accessToken()).statusCode()).isEqualTo(200);
    }

    private HttpResponse<String> post(LoggedIn user, String path, Map<String, ?> body) {
        return api.send("POST", base + path, body == null ? null : ApiClient.body(body), user.accessToken());
    }

    private HttpResponse<String> put(String json) {
        return api.send("PUT", base + "/metadata", json, owner.accessToken());
    }
}
