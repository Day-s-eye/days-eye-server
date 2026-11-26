package com.dayseye.server.page;

import static org.assertj.core.api.Assertions.assertThat;

import com.dayseye.server.IntegrationTest;
import com.dayseye.server.TestcontainersConfiguration;
import com.dayseye.server.support.ApiAssertions;
import com.dayseye.server.support.ApiClient;
import com.dayseye.server.support.FakeWorker;
import com.dayseye.server.support.TestPages;
import com.dayseye.server.support.TestProjects;
import com.dayseye.server.support.TestProjects.LoggedIn;
import com.dayseye.server.user.domain.UserRole;
import java.net.URLEncoder;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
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

/** 페이지 API: 업로드 검사·순번 중복, 목록 거르기·폴링, 상세·재촬영의 권한과 단계 규칙 */
@IntegrationTest
class PageApiTest {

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
    long projectId;

    @BeforeEach
    void setUp() {
        TestPages.ensureBucket(s3Client);
        api = new ApiClient(environment);
        owner = TestProjects.user(api, jdbc, UserRole.PRODUCER);
        projectId = TestProjects.create(api, owner, "페이지");
    }

    @Test
    void 업로드는_페이지와_사진_v1과_OCR_작업을_함께_만든다() {
        JsonNode page = TestPages.uploadOk(api, owner, projectId, 7);

        long pageId = page.get("id").asLong();
        assertThat(page.get("seq").asInt()).isEqualTo(7);
        assertThat(page.get("captureMode").asString()).isEqualTo("SINGLE");
        assertThat(page.get("proofSkipped").asBoolean()).isFalse();
        assertThat(page.get("detectedPageNo").isNull()).isTrue();
        Map<String, Object> row = jdbc.queryForMap("""
                SELECT p.status, i.version, i.image_key, i.thumb_key, i.uploaded_by FROM pages p
                JOIN page_images i ON i.id = p.current_image_id WHERE p.id = ?
                """, pageId);
        assertThat(row).containsEntry("status", "UPLOADED").containsEntry("version", 1)
                .containsEntry("image_key", "projects/" + projectId + "/pages/" + pageId + "/img/v1/original.jpg")
                .containsEntry("uploaded_by", owner.userId());
        Map<String, Object> job = jdbc.queryForMap("SELECT type, status, page_id, image_id, payload FROM jobs WHERE page_id = ?", pageId);
        assertThat(job).containsEntry("type", "OCR").containsEntry("status", "PENDING");
        assertThat(job.get("payload").toString()).contains("img/v1/original.jpg");
    }

    @Test
    void png도_올릴_수_있고_원본은_png로_저장한다() {
        HttpResponse<String> response = TestPages.upload(api, owner.accessToken(), projectId, 1, "page.png", "image/png",
                TestPages.png(300, 400));

        assertThat(response.statusCode()).as(response.body()).isEqualTo(201);
        long pageId = ApiClient.json(response).get("id").asLong();
        assertThat(s3Client.headObject(b -> b.bucket(TestcontainersConfiguration.S3_BUCKET)
                .key("projects/" + projectId + "/pages/" + pageId + "/img/v1/original.png")).contentType()).isEqualTo("image/png");
    }

    @Test
    void 같은_순번이면_409와_이미_있는_페이지_정보() {
        long pageId = TestPages.uploadOk(api, owner, projectId, 3).get("id").asLong();

        HttpResponse<String> response = TestPages.upload(api, owner.accessToken(), projectId, 3, "again.jpg", "image/jpeg",
                TestPages.jpeg(100, 100));

        ApiAssertions.assertError(response, 409, "SEQ_DUPLICATE");
        JsonNode body = ApiClient.json(response);
        assertThat(body.get("fields").get(0).get("field").asString()).isEqualTo("seq");
        assertThat(body.get("latest").get("pageId").asLong()).isEqualTo(pageId);
        assertThat(body.get("latest").get("seq").asInt()).isEqualTo(3);
        assertThat(body.get("latest").get("imageVersion").asInt()).isEqualTo(1);
        assertThat(body.get("latest").get("uploadedAt").asString()).endsWith("+09:00");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM pages WHERE project_id = ?", Integer.class, projectId)).isEqualTo(1);
    }

    @Test
    void 사진이_아니거나_읽을_수_없으면_400_INVALID_FILE이고_아무것도_남지_않는다() {
        HttpResponse<String> fakeJpeg = TestPages.upload(api, owner.accessToken(), projectId, 1, "fake.jpg", "image/jpeg",
                TestProjects.jpeg(2048));
        HttpResponse<String> text = TestPages.upload(api, owner.accessToken(), projectId, 1, "a.jpg", "image/jpeg",
                "hello".getBytes(StandardCharsets.UTF_8));

        ApiAssertions.assertError(fakeJpeg, 400, "INVALID_FILE");
        ApiAssertions.assertError(text, 400, "INVALID_FILE");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM pages WHERE project_id = ?", Integer.class, projectId)).isZero();
    }

    @Test
    void 입력값이_빠지거나_틀리면_400_INVALID_INPUT() {
        byte[] jpeg = TestPages.jpeg(50, 50);
        String path = TestPages.pagesPath(projectId);

        HttpResponse<String> zeroSeq = api.multipart("POST", path, owner.accessToken(),
                Map.of("seq", "0", "captureMode", "SINGLE"), "image", "a.jpg", "image/jpeg", jpeg);
        HttpResponse<String> noMode = api.multipart("POST", path, owner.accessToken(),
                Map.of("seq", "1"), "image", "a.jpg", "image/jpeg", jpeg);
        HttpResponse<String> badMode = api.multipart("POST", path, owner.accessToken(),
                Map.of("seq", "1", "captureMode", "TRIPLE"), "image", "a.jpg", "image/jpeg", jpeg);
        HttpResponse<String> noImage = api.multipart("POST", path, owner.accessToken(),
                Map.of("seq", "1", "captureMode", "SINGLE"), null, null, null, null);

        ApiAssertions.assertFieldError(zeroSeq, "INVALID_INPUT", "seq");
        ApiAssertions.assertFieldError(noMode, "INVALID_INPUT", "captureMode");
        ApiAssertions.assertFieldError(badMode, "INVALID_INPUT", "captureMode");
        ApiAssertions.assertFieldError(noImage, "INVALID_INPUT", "image");
    }

    @Test
    void 업로드는_주인만_촬영_단계에서만() {
        LoggedIn other = TestProjects.user(api, jdbc, UserRole.PRODUCER);
        LoggedIn admin = TestProjects.user(api, jdbc, UserRole.ADMIN);
        byte[] jpeg = TestPages.jpeg(50, 50);

        ApiAssertions.assertError(TestPages.upload(api, other.accessToken(), projectId, 1, "a.jpg", "image/jpeg", jpeg), 403, "FORBIDDEN");
        ApiAssertions.assertError(TestPages.upload(api, admin.accessToken(), projectId, 1, "a.jpg", "image/jpeg", jpeg), 403, "FORBIDDEN");
        ApiAssertions.assertError(TestPages.upload(api, owner.accessToken(), 999_999, 1, "a.jpg", "image/jpeg", jpeg), 404, "PROJECT_NOT_FOUND");

        TestProjects.setStatus(jdbc, projectId, "METADATA_REVIEW");
        ApiAssertions.assertError(TestPages.upload(api, owner.accessToken(), projectId, 1, "a.jpg", "image/jpeg", jpeg), 409, "INVALID_STATE");
    }

    @Test
    void 목록은_상태로_거르고_updatedSince_이후_바뀐_페이지만_준다() {
        long p1 = TestPages.uploadOk(api, owner, projectId, 1).get("id").asLong();
        long p2 = TestPages.uploadOk(api, owner, projectId, 2).get("id").asLong();
        TestPages.uploadOk(api, owner, projectId, 3);
        jdbc.update("UPDATE pages SET status = 'RETAKE_REQUESTED' WHERE id = ?", p2);
        jdbc.update("UPDATE pages SET updated_at = UTC_TIMESTAMP() - INTERVAL 1 HOUR WHERE project_id = ?", projectId);
        jdbc.update("UPDATE pages SET updated_at = UTC_TIMESTAMP() WHERE id = ?", p1);

        JsonNode retakes = ApiClient.json(api.get(TestPages.pagesPath(projectId) + "?status=RETAKE_REQUESTED", owner.accessToken()));
        JsonNode two = ApiClient.json(api.get(TestPages.pagesPath(projectId) + "?status=RETAKE_REQUESTED&status=UPLOADED",
                owner.accessToken()));
        JsonNode all = ApiClient.json(api.get(TestPages.pagesPath(projectId), owner.accessToken()));
        String since = URLEncoder.encode(all.get("serverTime").asString(), StandardCharsets.UTF_8);
        JsonNode changed = ApiClient.json(api.get(TestPages.pagesPath(projectId) + "?updatedSince=" + since, owner.accessToken()));

        assertThat(retakes.get("items")).hasSize(1);
        assertThat(retakes.get("items").get(0).get("id").asLong()).isEqualTo(p2);
        assertThat(retakes.get("progress").get("totalPages").asInt()).isEqualTo(3);
        assertThat(two.get("items")).hasSize(3);
        assertThat(all.get("items").get(0).get("seq").asInt()).isEqualTo(1);
        assertThat(all.get("serverTime").asString()).endsWith("+09:00");
        assertThat(changed.get("items")).extracting(item -> item.get("id").asLong()).containsExactly(p1);
        assertThat(changed.get("progress").get("totalPages").asInt()).isEqualTo(3);
    }

    @Test
    void 목록의_잘못된_조건은_400() {
        ApiAssertions.assertError(api.get(TestPages.pagesPath(projectId) + "?status=DONE", owner.accessToken()), 400, "INVALID_INPUT");
        ApiAssertions.assertError(api.get(TestPages.pagesPath(projectId) + "?updatedSince=yesterday", owner.accessToken()),
                400, "INVALID_INPUT");
    }

    @Test
    void 페이지가_없으면_빈_목록() {
        JsonNode list = ApiClient.json(api.get(TestPages.pagesPath(projectId), owner.accessToken()));

        assertThat(list.get("items")).isEmpty();
        assertThat(list.get("progress").get("percent").asInt()).isZero();
    }

    @Test
    void 보기는_주인과_관리자만_삭제된_프로젝트의_페이지는_404() {
        long pageId = TestPages.uploadOk(api, owner, projectId, 1).get("id").asLong();
        LoggedIn other = TestProjects.user(api, jdbc, UserRole.PRODUCER);
        LoggedIn admin = TestProjects.user(api, jdbc, UserRole.ADMIN);

        ApiAssertions.assertError(api.get(TestPages.pagesPath(projectId), other.accessToken()), 403, "FORBIDDEN");
        ApiAssertions.assertError(api.get(TestPages.pagePath(pageId), other.accessToken()), 403, "FORBIDDEN");
        ApiAssertions.assertError(api.get(TestPages.pagePath(pageId) + "/texts", other.accessToken()), 403, "FORBIDDEN");
        assertThat(api.get(TestPages.pagesPath(projectId), admin.accessToken()).statusCode()).isEqualTo(200);
        assertThat(api.get(TestPages.pagePath(pageId), admin.accessToken()).statusCode()).isEqualTo(200);
        assertThat(api.get(TestPages.pagePath(pageId) + "/texts", admin.accessToken()).statusCode()).isEqualTo(200);
        ApiAssertions.assertError(api.get(TestPages.pagePath(999_999), owner.accessToken()), 404, "PAGE_NOT_FOUND");

        assertThat(api.send("DELETE", TestProjects.PROJECTS + "/" + projectId, null, owner.accessToken()).statusCode()).isEqualTo(204);
        ApiAssertions.assertError(api.get(TestPages.pagePath(pageId), owner.accessToken()), 404, "PAGE_NOT_FOUND");
        ApiAssertions.assertError(api.get(TestPages.pagesPath(projectId), owner.accessToken()), 404, "PROJECT_NOT_FOUND");
        ApiAssertions.assertError(TestPages.replace(api, owner.accessToken(), pageId, TestPages.jpeg(50, 50)), 404, "PAGE_NOT_FOUND");
    }

    @Test
    void 재촬영은_진행_중_작업을_취소하고_시도_이력을_닫는다() {
        long pageId = TestPages.uploadOk(api, owner, projectId, 1).get("id").asLong();
        FakeWorker worker = new FakeWorker(jdbc, new TransactionTemplate(transactionManager), s3Client, "fake-replace", projectId);
        FakeWorker.Claimed running = worker.claim("OCR").orElseThrow();

        HttpResponse<String> response = TestPages.replace(api, owner.accessToken(), pageId, TestPages.jpeg(64, 64));

        assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
        assertThat(jdbc.queryForObject("SELECT status FROM jobs WHERE id = ?", String.class, running.jobId())).isEqualTo("CANCELED");
        assertThat(jdbc.queryForObject("SELECT result FROM job_attempts WHERE job_id = ?", String.class, running.jobId()))
                .isEqualTo("CANCELED");
        assertThat(jdbc.queryForList("SELECT status FROM jobs WHERE page_id = ? AND type = 'OCR' ORDER BY id", String.class, pageId))
                .containsExactly("CANCELED", "PENDING");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM page_images WHERE page_id = ?", Integer.class, pageId)).isEqualTo(2);
    }

    @Test
    void 재촬영도_주인만_촬영_단계에서만() {
        long pageId = TestPages.uploadOk(api, owner, projectId, 1).get("id").asLong();
        LoggedIn other = TestProjects.user(api, jdbc, UserRole.PRODUCER);

        ApiAssertions.assertError(TestPages.replace(api, other.accessToken(), pageId, TestPages.jpeg(50, 50)), 403, "FORBIDDEN");
        ApiAssertions.assertError(TestPages.replace(api, owner.accessToken(), pageId, TestProjects.jpeg(10)), 400, "INVALID_FILE");
        TestProjects.setStatus(jdbc, projectId, "METADATA_RUNNING");
        ApiAssertions.assertError(TestPages.replace(api, owner.accessToken(), pageId, TestPages.jpeg(50, 50)), 409, "INVALID_STATE");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM page_images WHERE page_id = ?", Integer.class, pageId)).isEqualTo(1);
    }
}
