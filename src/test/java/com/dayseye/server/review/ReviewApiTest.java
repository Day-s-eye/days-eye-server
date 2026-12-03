package com.dayseye.server.review;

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

/** 검수 API: 판정할 수 있는 상태, 정정의 버전 충돌·상태 규칙, 입력 검사, 권한 */
@IntegrationTest
class ReviewApiTest {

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
    long bookId;
    long pageId;
    FakeWorker worker;

    @BeforeEach
    void setUp() {
        TestPages.ensureBucket(s3Client);
        api = new ApiClient(environment);
        owner = TestProjects.user(api, jdbc, UserRole.PRODUCER);
        bookId = TestProjects.book(api, owner, "검수");
        pageId = TestPages.uploadOk(api, owner, bookId, 1).get("id").asLong();
        worker = new FakeWorker(jdbc, new TransactionTemplate(transactionManager), s3Client, "fake-review", bookId);
    }

    @Test
    void 교열이_끝나지_않은_페이지는_판정할_수_없다() {
        ApiAssertions.assertError(review("O"), 409, "REVIEW_NOT_READY");

        worker.completeOcr(worker.claim("OCR").orElseThrow(), "OCR", "1");
        ApiAssertions.assertError(review("O"), 409, "REVIEW_NOT_READY");

        worker.completeProofread(worker.claim("PROOFREAD").orElseThrow(), "교열");
        assertThat(review("X_TEXT").statusCode()).isEqualTo(200);
        ApiAssertions.assertError(review("O"), 409, "REVIEW_NOT_READY"); // 정정 대기는 텍스트를 고쳐야 다시 판정
    }

    @Test
    void 재촬영_요청은_다시_판정해_되돌릴_수_있다() {
        worker.processAllPageJobs();
        assertThat(review("X_PHOTO").statusCode()).isEqualTo(200);

        JsonNode undone = ApiClient.json(review("O"));

        assertThat(undone.get("page").get("status").asString()).isEqualTo("VERIFIED");
        assertThat(undone.get("progress").get("percent").asInt()).isEqualTo(100);
        JsonNode retakes = ApiClient.json(api.get(TestPages.pagesPath(bookId) + "?status=RETAKE_REQUESTED", owner.accessToken()));
        assertThat(retakes.get("items")).isEmpty();

        // 글자 문제로 바꿔 판정할 수도 있다 (새 사진 없이 지금 텍스트를 고친다)
        assertThat(review("X_PHOTO").statusCode()).isEqualTo(200);
        assertThat(ApiClient.json(review("X_TEXT")).get("page").get("status").asString()).isEqualTo("CORRECTION_PENDING");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM jobs WHERE page_id = ? AND status IN ('PENDING','RUNNING')",
                Integer.class, pageId)).isZero();
    }

    @Test
    void 판정을_바꿀_수_있고_사진_문제는_재촬영_목록에_나온다() {
        worker.processAllPageJobs();

        JsonNode verified = ApiClient.json(review("O"));
        JsonNode retake = ApiClient.json(review("X_PHOTO"));

        assertThat(verified.get("page").get("reviewResult").asString()).isEqualTo("O");
        assertThat(verified.get("progress").get("percent").asInt()).isEqualTo(100);
        assertThat(retake.get("page").get("status").asString()).isEqualTo("RETAKE_REQUESTED");
        assertThat(retake.get("progress").get("percent").asInt()).isZero();
        JsonNode retakes = ApiClient.json(api.get(TestPages.pagesPath(bookId) + "?status=RETAKE_REQUESTED", owner.accessToken()));
        assertThat(retakes.get("items")).hasSize(1);
        JsonNode detail = ApiClient.json(api.get(TestPages.pagePath(pageId), owner.accessToken()));
        assertThat(detail.get("reviewedBy").get("id").asLong()).isEqualTo(owner.userId());
        assertThat(detail.get("reviewedAt").asString()).endsWith("+09:00");
    }

    @Test
    void 판정_입력값_검사() {
        worker.processAllPageJobs();
        String path = TestPages.pagePath(pageId) + "/review";

        ApiAssertions.assertFieldError(api.send("POST", path, "{}", owner.accessToken()), "INVALID_INPUT", "result");
        ApiAssertions.assertFieldError(api.send("POST", path, "{\"result\":\"MAYBE\"}", owner.accessToken()), "INVALID_INPUT", "result");
        ApiAssertions.assertFieldError(api.send("POST", path, "{\"result\":\"O\",\"memo\":\"x\"}", owner.accessToken()),
                "INVALID_INPUT", "memo");
    }

    @Test
    void 판정과_정정은_주인만_촬영_단계에서만() {
        worker.processAllPageJobs();
        LoggedIn admin = TestProjects.user(api, jdbc, UserRole.ADMIN);
        LoggedIn other = TestProjects.user(api, jdbc, UserRole.PRODUCER);

        ApiAssertions.assertError(review(admin, "O"), 403, "FORBIDDEN");
        ApiAssertions.assertError(review(other, "O"), 403, "FORBIDDEN");
        ApiAssertions.assertError(correct(other, 2, "x"), 403, "FORBIDDEN");
        ApiAssertions.assertError(api.send("POST", TestPages.pagePath(999_999) + "/review",
                ApiClient.body(Map.of("result", "O")), owner.accessToken()), 404, "PAGE_NOT_FOUND");

        TestProjects.setStatus(jdbc, bookId, "METADATA_RUNNING");
        ApiAssertions.assertError(review("O"), 409, "INVALID_STATE");
        ApiAssertions.assertError(correct(owner, 2, "x"), 409, "INVALID_STATE");
    }

    @Test
    void 최신_버전이_아니면_409_VERSION_CONFLICT와_최신_텍스트() {
        worker.processAllPageJobs();
        assertThat(correct(owner, 2, "먼저 고친 본문").statusCode()).isEqualTo(201);

        HttpResponse<String> stale = correct(owner, 2, "늦게 고친 본문");

        JsonNode body = ApiAssertions.assertError(stale, 409, "VERSION_CONFLICT");
        assertThat(body.get("fields").get(0).get("field").asString()).isEqualTo("baseVersion");
        assertThat(body.get("fields").get(0).get("reason").asString()).contains("3");
        assertThat(body.get("latest").get("version").asInt()).isEqualTo(3);
        assertThat(body.get("latest").get("kind").asString()).isEqualTo("HUMAN");
        assertThat(body.get("latest").get("content").asString()).isEqualTo("먼저 고친 본문");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM page_texts WHERE page_id = ?", Integer.class, pageId)).isEqualTo(3);
    }

    @Test
    void 정정은_검수_대기와_정정_대기에서만_VERIFIED는_판정을_먼저_바꿔야_한다() {
        ApiAssertions.assertError(correct(owner, 1, "x"), 409, "INVALID_STATE");
        worker.processAllPageJobs();
        review("O");

        ApiAssertions.assertError(correct(owner, 2, "x"), 409, "INVALID_STATE");

        review("X_TEXT");
        JsonNode corrected = ApiClient.json(correct(owner, 2, "고침"));
        assertThat(corrected.get("pageStatus").asString()).isEqualTo("PROOF_DONE");
        assertThat(corrected.get("text").get("baseVersion")).isNull();
        assertThat(corrected.get("text").get("confidence").isNull()).isTrue();
        assertThat(corrected.get("text").get("imageVersion").asInt()).isEqualTo(1);
    }

    @Test
    void 글자가_없는_쪽은_빈_본문으로_고칠_수_있다() {
        worker.processAllPageJobs();

        HttpResponse<String> response = correct(owner, 2, "");

        assertThat(response.statusCode()).as(response.body()).isEqualTo(201);
        JsonNode detail = ApiClient.json(api.get(TestPages.pagePath(pageId), owner.accessToken()));
        assertThat(detail.get("latestText").get("content").asString()).isEmpty();
    }

    @Test
    void 정정_입력값_검사() {
        worker.processAllPageJobs();
        String path = TestPages.pagePath(pageId) + "/texts";

        ApiAssertions.assertFieldError(api.send("POST", path, ApiClient.body(Map.of("content", "x")), owner.accessToken()),
                "INVALID_INPUT", "baseVersion");
        ApiAssertions.assertFieldError(api.send("POST", path, ApiClient.body(Map.of("baseVersion", 0, "content", "x")),
                owner.accessToken()), "INVALID_INPUT", "baseVersion");
        ApiAssertions.assertFieldError(api.send("POST", path, ApiClient.body(Map.of("baseVersion", 2, "content", "가".repeat(50_001))),
                owner.accessToken()), "INVALID_INPUT", "content");
        ApiAssertions.assertFieldError(api.send("POST", path,
                ApiClient.body(Map.of("baseVersion", 2, "content", "x", "kind", "HUMAN")), owner.accessToken()), "INVALID_INPUT", "kind");
    }

    private HttpResponse<String> review(String result) {
        return review(owner, result);
    }

    private HttpResponse<String> review(LoggedIn user, String result) {
        return api.send("POST", TestPages.pagePath(pageId) + "/review", ApiClient.body(Map.of("result", result)), user.accessToken());
    }

    private HttpResponse<String> correct(LoggedIn user, int baseVersion, String content) {
        return api.send("POST", TestPages.pagePath(pageId) + "/texts",
                ApiClient.body(Map.of("baseVersion", baseVersion, "content", content)), user.accessToken());
    }
}
