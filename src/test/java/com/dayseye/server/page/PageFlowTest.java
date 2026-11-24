package com.dayseye.server.page;

import static org.assertj.core.api.Assertions.assertThat;

import com.dayseye.server.IntegrationTest;
import com.dayseye.server.TestcontainersConfiguration;
import com.dayseye.server.support.ApiClient;
import com.dayseye.server.support.FakeWorker;
import com.dayseye.server.support.TestPages;
import com.dayseye.server.support.TestProjects;
import com.dayseye.server.support.TestProjects.LoggedIn;
import com.dayseye.server.user.domain.UserRole;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.env.Environment;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import software.amazon.awssdk.services.s3.S3Client;
import tools.jackson.databind.JsonNode;

/**
 * 5단계 완료 기준을 API만으로: 업로드(페이지·사진·OCR 작업 한 트랜잭션) → 임시 워커가 OCR·교열 →
 * 상세(원본·OCR·교열) → 판정 O/X → 정정(새 버전) → 재촬영(사진 v2, OCR 재등록) → 다시 한 바퀴.
 */
@IntegrationTest
class PageFlowTest {

    @Autowired
    Environment environment;
    @Autowired
    JdbcTemplate jdbc;
    @Autowired
    S3Client s3Client;
    @Autowired
    PlatformTransactionManager transactionManager;

    @Test
    void 촬영부터_OCR_검수까지_한_바퀴() throws Exception {
        TestPages.ensureBucket(s3Client);
        ApiClient api = new ApiClient(environment);
        LoggedIn owner = TestProjects.user(api, jdbc, UserRole.PRODUCER);
        long projectId = TestProjects.create(api, owner, "한바퀴");
        FakeWorker worker = new FakeWorker(jdbc, new TransactionTemplate(transactionManager), s3Client, "fake-flow", projectId);

        // 1) 업로드 2쪽: UPLOADED, OCR 대기
        JsonNode first = TestPages.uploadOk(api, owner, projectId, 1);
        JsonNode second = TestPages.uploadOk(api, owner, projectId, 2);
        long page1 = first.get("id").asLong();
        long page2 = second.get("id").asLong();
        assertThat(first.get("status").asString()).isEqualTo("UPLOADED");
        assertThat(first.get("imageVersion").asInt()).isEqualTo(1);
        assertThat(first.get("processing").get("type").asString()).isEqualTo("OCR");
        assertThat(first.get("processing").get("status").asString()).isEqualTo("PENDING");
        assertThat(first.get("thumbUrl").asString()).contains("thumb.jpg").contains("X-Amz-Expires=300");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM jobs WHERE project_id = ? AND type = 'OCR' AND status = 'PENDING'",
                Integer.class, projectId)).isEqualTo(2);
        HttpResponse<byte[]> thumb = HttpClient.newHttpClient().send(
                HttpRequest.newBuilder(URI.create(first.get("thumbUrl").asString())).build(), HttpResponse.BodyHandlers.ofByteArray());
        assertThat(thumb.statusCode()).isEqualTo(200);
        assertThat(thumb.body()).startsWith((byte) 0xFF, (byte) 0xD8);

        // 2) 임시 워커가 OCR → 교열 (OCR 2건 + 교열 2건)
        assertThat(worker.processAllPageJobs()).isEqualTo(4);
        JsonNode detail = get(api, owner, TestPages.pagePath(page1));
        assertThat(detail.get("status").asString()).isEqualTo("PROOF_DONE");
        assertThat(detail.get("detectedPageNo").asString()).isEqualTo("1");
        assertThat(detail.get("ocrText").get("content").asString()).isEqualTo("OCR 결과 (" + page1 + ")");
        assertThat(detail.get("proofText").get("content").asString()).isEqualTo("교열 결과 (" + page1 + ")");
        assertThat(detail.get("latestText").get("version").asInt()).isEqualTo(2);
        assertThat(detail.get("latestText").get("kind").asString()).isEqualTo("PROOF");
        assertThat(detail.get("processing").isNull()).isTrue();
        assertThat(detail.get("prevPageId").isNull()).isTrue();
        assertThat(detail.get("nextPageId").asLong()).isEqualTo(page2);
        assertThat(detail.get("image").get("url").asString()).contains("original.jpg");

        // 3) 판정: 1쪽 O, 2쪽 X_TEXT → 정정 → 다시 O
        JsonNode reviewed = post(api, owner, TestPages.pagePath(page1) + "/review", Map.of("result", "O"), 200);
        assertThat(reviewed.get("page").get("status").asString()).isEqualTo("VERIFIED");
        assertThat(reviewed.get("progress").get("percent").asInt()).isEqualTo(50);
        post(api, owner, TestPages.pagePath(page2) + "/review", Map.of("result", "X_TEXT"), 200);
        JsonNode corrected = post(api, owner, TestPages.pagePath(page2) + "/texts",
                Map.of("baseVersion", 2, "content", "사람이 고친 본문"), 201);
        assertThat(corrected.get("text").get("version").asInt()).isEqualTo(3);
        assertThat(corrected.get("text").get("kind").asString()).isEqualTo("HUMAN");
        assertThat(corrected.get("text").get("createdBy").get("id").asLong()).isEqualTo(owner.userId());
        assertThat(corrected.get("pageStatus").asString()).isEqualTo("PROOF_DONE");
        JsonNode done = post(api, owner, TestPages.pagePath(page2) + "/review", Map.of("result", "O"), 200);
        assertThat(done.get("progress").get("percent").asInt()).isEqualTo(100);

        JsonNode history = get(api, owner, TestPages.pagePath(page2) + "/texts");
        assertThat(history.get("items")).hasSize(3);
        assertThat(history.get("items").get(0).get("content").asString()).isEqualTo("사람이 고친 본문");

        // 4) 재촬영: 사진 v2, UPLOADED, 판정 초기화, OCR 재등록. 이전 텍스트는 이력으로만
        HttpResponse<String> retake = TestPages.replace(api, owner.accessToken(), page1, TestPages.jpeg(600, 900));
        assertThat(retake.statusCode()).as(retake.body()).isEqualTo(200);
        JsonNode retaken = ApiClient.json(retake);
        assertThat(retaken.get("imageVersion").asInt()).isEqualTo(2);
        assertThat(retaken.get("status").asString()).isEqualTo("UPLOADED");
        assertThat(retaken.get("reviewResult").isNull()).isTrue();
        assertThat(retaken.get("seq").asInt()).isEqualTo(1);
        JsonNode afterRetake = get(api, owner, TestPages.pagePath(page1));
        assertThat(afterRetake.get("ocrText").isNull()).isTrue();
        assertThat(afterRetake.get("latestText").isNull()).isTrue();
        assertThat(get(api, owner, TestPages.pagePath(page1) + "/texts").get("items")).isEmpty();
        JsonNode allTexts = get(api, owner, TestPages.pagePath(page1) + "/texts?allImages=true");
        assertThat(allTexts.get("items")).hasSize(2);
        assertThat(allTexts.get("items").get(0).get("imageVersion").asInt()).isEqualTo(1);

        // 5) 다시 한 바퀴: 새 사진의 텍스트는 버전이 이어진다 (v3 OCR, v4 교열)
        assertThat(worker.processAllPageJobs()).isEqualTo(2);
        JsonNode again = get(api, owner, TestPages.pagePath(page1));
        assertThat(again.get("status").asString()).isEqualTo("PROOF_DONE");
        assertThat(again.get("latestText").get("version").asInt()).isEqualTo(4);
        assertThat(again.get("latestText").get("imageVersion").asInt()).isEqualTo(2);

        JsonNode list = get(api, owner, TestPages.pagesPath(projectId));
        assertThat(list.get("items")).hasSize(2);
        assertThat(list.get("progress").get("verifiedPages").asInt()).isEqualTo(1);
        assertThat(s3Client.headObject(b -> b.bucket(TestcontainersConfiguration.S3_BUCKET)
                .key("projects/" + projectId + "/pages/" + page1 + "/img/v2/original.jpg")).contentLength()).isPositive();
    }

    private static JsonNode get(ApiClient api, LoggedIn user, String path) {
        HttpResponse<String> response = api.get(path, user.accessToken());
        assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
        return ApiClient.json(response);
    }

    private static JsonNode post(ApiClient api, LoggedIn user, String path, Map<String, ?> body, int expectedStatus) {
        HttpResponse<String> response = api.send("POST", path, ApiClient.body(body), user.accessToken());
        assertThat(response.statusCode()).as(response.body()).isEqualTo(expectedStatus);
        return ApiClient.json(response);
    }
}
