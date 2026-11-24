package com.dayseye.server.production;

import static org.assertj.core.api.Assertions.assertThat;

import com.dayseye.server.IntegrationTest;
import com.dayseye.server.notification.service.WorkerMailRelay;
import com.dayseye.server.support.ApiAssertions;
import com.dayseye.server.support.ApiClient;
import com.dayseye.server.support.FakeMailGateway;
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
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

/**
 * 6단계 완료 기준을 API만으로: 책 한 권이 끝까지.
 * 검증 완료 → (워커) 메타데이터 → DAISY 구조 수정 → 변환 요청 → (워커) 완성 파일 + 변환 완료 메일
 * → 관장 되돌리기(검수 요청 메일) → 다시 변환 → 최종 승인 → 내보내기.
 */
@IntegrationTest
class ProductionFlowTest {

    private static final JsonMapper JSON = JsonMapper.builder().build();

    @Autowired
    Environment environment;
    @Autowired
    JdbcTemplate jdbc;
    @Autowired
    S3Client s3Client;
    @Autowired
    PlatformTransactionManager transactionManager;
    @Autowired
    WorkerMailRelay workerMailRelay;
    @Autowired
    FakeMailGateway mailGateway;

    @Test
    void 책_한_권이_끝까지() throws Exception {
        TestPages.ensureBucket(s3Client);
        ApiClient api = new ApiClient(environment);
        LoggedIn owner = TestProjects.user(api, jdbc, UserRole.PRODUCER);
        LoggedIn reviewer = TestProjects.user(api, jdbc, UserRole.FINAL_REVIEWER);
        long projectId = TestProjects.create(api, owner, "완주");
        String base = TestProjects.PROJECTS + "/" + projectId;
        FakeWorker worker = new FakeWorker(jdbc, new TransactionTemplate(transactionManager), s3Client, "fake-book", projectId);

        // 촬영·검수: 2쪽 모두 O
        long p1 = TestPages.uploadOk(api, owner, projectId, 1).get("id").asLong();
        long p2 = TestPages.uploadOk(api, owner, projectId, 2).get("id").asLong();
        worker.processAllPageJobs();
        for (long pageId : new long[] {p1, p2}) {
            send(api, owner, "POST", TestPages.pagePath(pageId) + "/review", Map.of("result", "O"), 200);
        }
        assertThat(get(api, owner, base + "/metadata").get("status").asString()).isEqualTo("NOT_STARTED");

        // 1) 검증 완료 → METADATA_RUNNING + 메타데이터 작업. 이후 업로드는 막힘
        JsonNode accepted = send(api, owner, "POST", base + "/verify-complete", null, 202);
        assertThat(accepted.get("projectStatus").asString()).isEqualTo("METADATA_RUNNING");
        assertThat(accepted.get("job").get("type").asString()).isEqualTo("METADATA");
        assertThat(accepted.get("job").get("status").asString()).isEqualTo("PENDING");
        ApiAssertions.assertError(TestPages.upload(api, owner.accessToken(), projectId, 3, "a.jpg", "image/jpeg",
                TestPages.jpeg(50, 50)), 409, "INVALID_STATE");
        JsonNode processing = get(api, owner, base + "/metadata");
        assertThat(processing.get("status").asString()).isEqualTo("PROCESSING");
        assertThat(processing.get("job").get("type").asString()).isEqualTo("METADATA");
        assertThat(processing.get("document").isNull()).isTrue();

        // 2) 워커가 메타데이터 v1(RULE) → METADATA_REVIEW
        assertThat(worker.completeMetadata(worker.claim("METADATA").orElseThrow(), FakeWorker.SAMPLE_METADATA)).isTrue();
        JsonNode ready = get(api, reviewer, base + "/metadata");
        assertThat(ready.get("status").asString()).isEqualTo("READY");
        assertThat(ready.get("version").asInt()).isEqualTo(1);
        assertThat(ready.get("source").asString()).isEqualTo("RULE");
        assertThat(ready.get("createdBy").isNull()).isTrue();
        assertThat(ready.get("needsCheckCount").asInt()).isEqualTo(2);
        assertThat(ready.get("document").get("blocks").get(1).get("type").asString()).isEqualTo("paragraph");

        // 3) DAISY 구조 수정: b2 글을 고치면 b2만 editedByHuman
        ObjectNode document = (ObjectNode) ready.get("document").deepCopy();
        ((ObjectNode) document.get("blocks").get(1)).put("text", "여섯 살 적에 나는").put("needsCheck", false);
        JsonNode updated = send(api, owner, "PUT", base + "/metadata", Map.of("baseVersion", 1, "document", document), 200);
        assertThat(updated.get("version").asInt()).isEqualTo(2);
        assertThat(updated.get("source").asString()).isEqualTo("HUMAN");
        assertThat(updated.get("createdBy").get("id").asLong()).isEqualTo(owner.userId());
        assertThat(updated.get("document").get("blocks").get(0).get("editedByHuman").asBoolean()).isFalse();
        assertThat(updated.get("document").get("blocks").get(1).get("editedByHuman").asBoolean()).isTrue();
        assertThat(updated.get("needsCheckCount").asInt()).isEqualTo(1);
        JsonNode stale = ApiAssertions.assertError(api.send("PUT", base + "/metadata",
                ApiClient.body(Map.of("baseVersion", 1, "document", document)), owner.accessToken()), 409, "VERSION_CONFLICT");
        assertThat(stale.get("latest").get("version").asInt()).isEqualTo(2);
        assertThat(stale.get("latest").get("source").asString()).isEqualTo("HUMAN");

        // 4) 변환 요청 → CONVERTING. 워커가 완성 파일 v1 → FINAL_REVIEW + 변환 완료 메일
        JsonNode building = send(api, owner, "POST", base + "/build", null, 202);
        assertThat(building.get("projectStatus").asString()).isEqualTo("CONVERTING");
        assertThat(building.get("job").get("type").asString()).isEqualTo("HWP_EXPORT");
        ApiAssertions.assertError(api.send("POST", base + "/build", null, owner.accessToken()), 409, "INVALID_STATE");
        assertThat(jdbc.queryForObject("SELECT JSON_EXTRACT(payload, '$.metadataVersion') FROM jobs WHERE project_id = ? AND type = 'HWP_EXPORT'",
                Integer.class, projectId)).isEqualTo(2);
        assertThat(worker.completeHwp(worker.claim("HWP_EXPORT").orElseThrow())).isTrue();
        String ownerEmail = jdbc.queryForObject("SELECT email FROM users WHERE id = ?", String.class, owner.userId());
        assertThat(workerMailRelay.relayPending()).isPositive();
        ApiAssertions.eventually(() -> mailGateway.sentTo(ownerEmail).stream().anyMatch(m -> m.subject().contains("변환 완료")));
        assertThat(workerMailRelay.relayPending()).as("두 번 보내지 않음").isZero();
        JsonNode finalReview = get(api, reviewer, base);
        assertThat(finalReview.get("status").asString()).isEqualTo("FINAL_REVIEW");
        assertThat(finalReview.get("latestBookFile").get("version").asInt()).isEqualTo(1);

        // 5) 관장이 되돌림 → METADATA_REVIEW + 제작 담당자에게 검수 요청 메일(사유)
        JsonNode returned = send(api, reviewer, "POST", base + "/return", Map.of("reason", "2쪽 제목 단계를 확인해 주세요"), 200);
        assertThat(returned.get("status").asString()).isEqualTo("METADATA_REVIEW");
        ApiAssertions.eventually(() -> mailGateway.sentTo(ownerEmail).stream()
                .anyMatch(m -> m.subject().contains("다시 검수") && m.body().contains("2쪽 제목 단계를 확인해 주세요")));

        // 6) 다시 변환 → 파일 v2. 예전 버전(1)으로 승인하려 하면 409, 최신(2)이면 COMPLETED
        send(api, owner, "POST", base + "/build", null, 202);
        worker.completeHwp(worker.claim("HWP_EXPORT").orElseThrow());
        JsonNode changed = ApiAssertions.assertError(api.send("POST", base + "/final-approve",
                ApiClient.body(Map.of("bookFileVersion", 1)), reviewer.accessToken()), 409, "BOOK_FILE_CHANGED");
        assertThat(changed.get("fields").get(0).get("reason").asString()).contains("2");
        JsonNode approved = send(api, reviewer, "POST", base + "/final-approve", Map.of("bookFileVersion", 2), 200);
        assertThat(approved.get("status").asString()).isEqualTo("COMPLETED");
        assertThat(approved.get("finalApprovedBy").get("id").asLong()).isEqualTo(reviewer.userId());
        assertThat(approved.get("finalApprovedAt").asString()).endsWith("+09:00");

        // 7) 내보내기: 5분짜리 다운로드 주소, 파일 이름은 도서명.hwpx, 다운로드 기록
        JsonNode export = get(api, owner, base + "/export");
        assertThat(export.get("fileName").asString()).isEqualTo("완주 도서.hwpx");
        assertThat(export.get("format").asString()).isEqualTo("HWPX");
        assertThat(export.get("version").asInt()).isEqualTo(2);
        assertThat(export.get("downloadUrl").asString()).contains("books/v2.hwpx").contains("response-content-disposition");
        HttpResponse<String> download = HttpClient.newHttpClient().send(
                HttpRequest.newBuilder(URI.create(export.get("downloadUrl").asString())).build(), HttpResponse.BodyHandlers.ofString());
        assertThat(download.statusCode()).isEqualTo(200);
        assertThat(download.body()).isEqualTo("PK fake hwpx v2");
        assertThat(download.headers().firstValue("Content-Disposition").orElse("")).contains("attachment");
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM export_logs e JOIN book_files b ON b.id = e.book_file_id
                WHERE b.project_id = ? AND e.exported_by = ?
                """, Integer.class, projectId, owner.userId())).isEqualTo(1);
    }

    private static JsonNode get(ApiClient api, LoggedIn user, String path) {
        HttpResponse<String> response = api.get(path, user.accessToken());
        assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
        return ApiClient.json(response);
    }

    private static JsonNode send(ApiClient api, LoggedIn user, String method, String path, Map<String, ?> body, int status) {
        HttpResponse<String> response = api.send(method, path, body == null ? null : JSON.writeValueAsString(body), user.accessToken());
        assertThat(response.statusCode()).as(response.body()).isEqualTo(status);
        return ApiClient.json(response);
    }
}
