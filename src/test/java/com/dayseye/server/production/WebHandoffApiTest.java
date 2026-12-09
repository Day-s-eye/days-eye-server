package com.dayseye.server.production;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.dayseye.server.IntegrationTest;
import com.dayseye.server.TestcontainersConfiguration;
import com.dayseye.server.support.ApiAssertions;
import com.dayseye.server.support.ApiClient;
import com.dayseye.server.support.FakeWorker;
import com.dayseye.server.support.TestAccounts;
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
import software.amazon.awssdk.services.s3.model.NoSuchKeyException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * 웹 요청 대응 (2026-12-09): 쪽별 구조 확인, 새 블록 종류, 구조 확인 이유(checks), 교열 표시(marks), 완료 후 다시 열기, 표지 삭제
 */
@IntegrationTest
class WebHandoffApiTest {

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
        bookId = TestProjects.book(api, owner, "웹 요청");
        base = TestProjects.BOOKS + "/" + bookId;
        worker = new FakeWorker(jdbc, new TransactionTemplate(transactionManager), s3Client, "fake-handoff", bookId);
    }

    // ───────── 쪽별 구조 확인 ─────────

    @Test
    void 구조_확인은_저장되고_구조가_바뀐_쪽만_풀린다() {
        long[] pages = twoPageMetadataReview();
        assertThat(reviewStructure(owner, pages[0], true, 1).statusCode()).isEqualTo(200);
        JsonNode second = ApiClient.json(reviewStructure(owner, pages[1], true, 1));
        assertThat(second.get("checked").asBoolean()).isTrue();
        assertThat(second.get("checkedBy").get("id").asLong()).isEqualTo(owner.userId());
        assertThat(second.get("metadataVersion").asInt()).isEqualTo(1);
        // 응답은 서울 시간, DB에는 UTC (공통 규칙 4)
        assertThat(second.get("checkedAt").asString()).endsWith("+09:00");
        assertThat(jdbc.queryForObject("""
                SELECT ABS(TIMESTAMPDIFF(SECOND, checked_at, UTC_TIMESTAMP())) FROM page_structure_reviews WHERE page_id = ?
                """, Long.class, pages[1])).isLessThan(120L);

        JsonNode list = ApiClient.json(api.get(base + "/structure-reviews", admin.accessToken())).get("items");
        assertThat(list).hasSize(2);
        assertThat(list.get(0).get("seq").asInt()).isEqualTo(1);
        assertThat(list.get(0).get("checked").asBoolean()).isTrue();

        // 둘째 쪽의 문단만 고치고, 첫 쪽은 확인 필요 표시만 바꾼다 → 둘째 쪽만 풀림
        JsonNode document = metadata().get("document").deepCopy();
        ((ObjectNode) document.get("blocks").get(1)).put("needsCheck", false);
        ((ObjectNode) document.get("blocks").get(3)).put("text", "고친 둘째 쪽");
        assertThat(putMetadata(1, document).statusCode()).isEqualTo(200);

        list = ApiClient.json(api.get(base + "/structure-reviews", owner.accessToken())).get("items");
        assertThat(list.get(0).get("checked").asBoolean()).isTrue();
        assertThat(list.get(1).get("checked").asBoolean()).isFalse();
        assertThat(list.get(1).get("checkedBy").isNull()).isTrue();
    }

    @Test
    void 구조_확인은_검수_단계와_최신_버전에서만() {
        long[] pages = twoPageMetadataReview();
        JsonNode conflict = ApiAssertions.assertError(reviewStructure(owner, pages[0], true, 2), 409, "VERSION_CONFLICT");
        assertThat(conflict.get("latest").get("version").asInt()).isEqualTo(1);
        ApiAssertions.assertFieldError(api.send("POST", TestPages.pagePath(pages[0]) + "/structure-review",
                "{\"checked\":true,\"metadataVersion\":1,\"memo\":1}", owner.accessToken()), "INVALID_INPUT", "memo");
        LoggedIn other = TestProjects.user(api, jdbc, UserRole.PRODUCER);
        ApiAssertions.assertError(reviewStructure(other, pages[0], true, 1), 403, "FORBIDDEN");
        ApiAssertions.assertError(api.get(base + "/structure-reviews", other.accessToken()), 403, "FORBIDDEN");

        assertThat(reviewStructure(owner, pages[0], true, 1).statusCode()).isEqualTo(200);
        JsonNode cleared = ApiClient.json(reviewStructure(owner, pages[0], false, 1));
        assertThat(cleared.get("checked").asBoolean()).isFalse();
        assertThat(cleared.get("metadataVersion").isNull()).isTrue();

        TestProjects.setStatus(jdbc, bookId, "FINAL_REVIEW");
        ApiAssertions.assertError(reviewStructure(owner, pages[0], true, 1), 409, "INVALID_STATE");
    }

    // ───────── 새 블록 종류와 checks ─────────

    @Test
    void 새_블록_종류를_저장하고_checks를_이어_준다() {
        long[] pages = twoPageMetadataReview();
        JsonNode ready = metadata();
        JsonNode checks = ready.get("checks");
        assertThat(checks).hasSize(3);
        assertThat(checks.get(0).get("pageId").asLong()).isEqualTo(pages[1]);
        assertThat(checks.get(0).get("seq").asInt()).isEqualTo(2);   // 워커가 0을 보내도 지금 순번으로
        assertThat(checks.get(2).get("pageId").isNull()).isTrue();

        ObjectNode document = (ObjectNode) ready.get("document").deepCopy();
        ArrayNode blocks = (ArrayNode) document.get("blocks");
        ((ObjectNode) blocks.get(1)).put("type", "list_item").put("listType", "number");
        blocks.remove(3);   // 둘째 쪽의 b4 (checks가 가리키는 블록)를 지운다
        ObjectNode heading = blocks.addObject();
        heading.put("id", "h1").put("type", "heading").put("level", 5).put("text", "작은 제목").putNull("pageNo")
                .put("blank", false).putNull("value").putNull("listType").putNull("table").put("needsCheck", false)
                .put("editedByHuman", false);
        ObjectNode table = blocks.addObject();
        table.put("id", "t1").put("type", "table").putNull("level").putNull("text").putNull("pageNo").put("blank", false)
                .putNull("value").putNull("listType").put("needsCheck", false).put("editedByHuman", false);
        ObjectNode content = table.putObject("table").put("headerRow", true).put("headerCol", false);
        ArrayNode rows = content.putArray("rows");
        rows.addArray().add("이름").add("값");
        rows.addArray().add("가").add("");

        JsonNode saved = ApiClient.json(putMetadata(1, document));
        JsonNode savedBlocks = saved.get("document").get("blocks");
        assertThat(savedBlocks.get(1).get("type").asString()).isEqualTo("list_item");
        assertThat(savedBlocks.get(1).get("listType").asString()).isEqualTo("number");
        assertThat(savedBlocks.get(3).get("level").asInt()).isEqualTo(5);
        assertThat(savedBlocks.get(4).get("table").get("rows").get(1).get(0).asString()).isEqualTo("가");
        // 지운 블록을 가리키던 것만 빠진다
        assertThat(saved.get("checks")).hasSize(2);
        assertThat(metadata().get("checks")).hasSize(2);
    }

    // ───────── 교열 표시 ─────────

    @Test
    void 교열_결과에_확인할_자리를_UTF16_위치로_준다() {
        long pageId = TestPages.uploadOk(api, owner, bookId, 1).get("id").asLong();
        FakeWorker.Claimed ocr = worker.claim("OCR").orElseThrow();
        worker.completeOcr(ocr, "😀가 '나", "1");
        FakeWorker.Claimed proof = worker.claim("PROOFREAD").orElseThrow();
        worker.completeProofread(proof, "😀가 ‘나", """
                {"marks": [{"pos": 3, "len": 1, "kind": "따옴표 짝이 안 맞음", "suggestion": "", "char": "‘"},
                           {"pos": 99, "len": 1, "kind": "범위 밖", "suggestion": "", "char": "?"}]}
                """);

        JsonNode detail = ApiClient.json(api.get(TestPages.pagePath(pageId), owner.accessToken()));
        JsonNode marks = detail.get("proofText").get("marks");
        assertThat(marks).hasSize(1);
        assertThat(marks.get(0).get("start").asInt()).isEqualTo(4);   // 😀는 UTF-16 두 칸
        assertThat(marks.get(0).get("length").asInt()).isEqualTo(1);
        assertThat(marks.get(0).get("char").asString()).isEqualTo("‘");
        assertThat(marks.get(0).get("suggestion").isNull()).isTrue();
        assertThat(detail.get("latestText").get("marks")).hasSize(1);
        assertThat(detail.get("ocrText").get("marks")).isEmpty();

        JsonNode history = ApiClient.json(api.get(TestPages.pagePath(pageId) + "/texts", owner.accessToken())).get("items");
        assertThat(history.get(0).get("kind").asString()).isEqualTo("PROOF");
        assertThat(history.get(0).get("marks").get(0).get("start").asInt()).isEqualTo(4);
        assertThat(history.get(1).get("marks")).isEmpty();
    }

    // ───────── 완료 후 다시 열기 ─────────

    @Test
    void 완료한_책을_다시_열면_구조_검수로_돌아가고_승인_기록은_남는다() {
        twoPageMetadataReview();
        assertThat(post(owner, "/build", null).statusCode()).isEqualTo(202);
        worker.completeHwp(worker.claim("HWP_EXPORT").orElseThrow());
        assertThat(post(owner, "/final-approve", Map.of("bookFileVersion", 1)).statusCode()).isEqualTo(200);
        Map<String, Object> file = jdbc.queryForMap("SELECT approved_by, approved_at FROM book_files WHERE book_id = ?", bookId);
        assertThat(((Number) file.get("approved_by")).longValue()).isEqualTo(owner.userId());
        assertThat(file.get("approved_at")).isNotNull();
        assertThat(jdbc.queryForObject("""
                SELECT ABS(TIMESTAMPDIFF(SECOND, approved_at, UTC_TIMESTAMP())) FROM book_files WHERE book_id = ?
                """, Long.class, bookId)).isLessThan(120L);   // UTC로 저장

        ApiAssertions.assertFieldError(post(owner, "/reopen", Map.of("reason", " ")), "INVALID_INPUT", "reason");
        ApiAssertions.assertError(post(admin, "/reopen", Map.of("reason", "오탈자")), 403, "FORBIDDEN");
        JsonNode reopened = ApiClient.json(post(owner, "/reopen", Map.of("reason", "12쪽 오탈자")));
        assertThat(reopened.get("status").asString()).isEqualTo("METADATA_REVIEW");
        assertThat(reopened.get("finalApprovedBy").get("id").asLong()).isEqualTo(owner.userId());   // 마지막 승인 기록
        ApiAssertions.assertError(post(owner, "/reopen", Map.of("reason", "다시")), 409, "INVALID_STATE");

        // 고치는 동안에도 승인한 파일(v1)은 받을 수 있고, 새로 변환한 파일(v2)은 승인 전까지 주지 않는다
        assertThat(ApiClient.json(api.get(base + "/export", admin.accessToken())).get("version").asInt()).isEqualTo(1);
        assertThat(post(owner, "/build", null).statusCode()).isEqualTo(202);
        worker.completeHwp(worker.claim("HWP_EXPORT").orElseThrow());
        assertThat(ApiClient.json(api.get(base + "/export", owner.accessToken())).get("version").asInt()).isEqualTo(1);
        assertThat(post(owner, "/final-approve", Map.of("bookFileVersion", 2)).statusCode()).isEqualTo(200);
        assertThat(ApiClient.json(api.get(base + "/export", owner.accessToken())).get("version").asInt()).isEqualTo(2);
        assertThat(jdbc.queryForList("SELECT approved_at FROM book_files WHERE book_id = ? ORDER BY version", Object.class, bookId))
                .doesNotContainNull().hasSize(2);   // 예전 파일의 승인 기록도 남는다

        // 완료했던 책이라 주인은 책도 프로젝트도 지울 수 없다 (관리자만)
        assertThat(post(owner, "/reopen", Map.of("reason", "한 번 더")).statusCode()).isEqualTo(200);
        ApiAssertions.assertError(api.send("DELETE", base, null, owner.accessToken()), 409, "INVALID_STATE");
        long projectId = TestProjects.projectIdOf(jdbc, bookId);
        ApiAssertions.assertError(api.send("DELETE", TestProjects.PROJECTS + "/" + projectId, null, owner.accessToken()),
                409, "INVALID_STATE");
        assertThat(api.send("DELETE", base, null, admin.accessToken()).statusCode()).isEqualTo(204);
    }

    @Test
    void 다시_연_책은_주인이_탈퇴해도_남고_승인한_파일을_받을_수_있다() {
        twoPageMetadataReview();
        assertThat(post(owner, "/build", null).statusCode()).isEqualTo(202);
        worker.completeHwp(worker.claim("HWP_EXPORT").orElseThrow());
        assertThat(post(owner, "/final-approve", Map.of("bookFileVersion", 1)).statusCode()).isEqualTo(200);
        assertThat(post(owner, "/reopen", Map.of("reason", "오탈자")).statusCode()).isEqualTo(200);

        assertThat(api.send("DELETE", "/api/v1/users/me", ApiClient.body(Map.of("password", TestAccounts.PASSWORD)),
                owner.accessToken()).statusCode()).isEqualTo(204);

        assertThat(jdbc.queryForObject("SELECT deleted_at FROM books WHERE id = ?", Object.class, bookId)).isNull();
        assertThat(ApiClient.json(api.get(base + "/export", admin.accessToken())).get("version").asInt()).isEqualTo(1);
    }

    // ───────── 표지 삭제 ─────────

    @Test
    void 표지를_지우면_기본_표지로() {
        assertThat(api.send("DELETE", base + "/cover", null, owner.accessToken()).statusCode()).isEqualTo(204);   // 없어도 성공
        assertThat(api.multipart("PUT", base + "/cover", owner.accessToken(), "image", "cover.png", "image/png",
                TestProjects.png()).statusCode()).isEqualTo(200);
        String key = jdbc.queryForObject("SELECT cover_key FROM books WHERE id = ?", String.class, bookId);

        LoggedIn other = TestProjects.user(api, jdbc, UserRole.PRODUCER);
        ApiAssertions.assertError(api.send("DELETE", base + "/cover", null, other.accessToken()), 403, "FORBIDDEN");
        assertThat(api.send("DELETE", base + "/cover", null, owner.accessToken()).statusCode()).isEqualTo(204);

        assertThat(ApiClient.json(api.get(base, owner.accessToken())).get("coverUrl").isNull()).isTrue();
        assertThatThrownBy(() -> s3Client.headObject(b -> b.bucket(TestcontainersConfiguration.S3_BUCKET).key(key)))
                .isInstanceOf(NoSuchKeyException.class);
        TestProjects.setStatus(jdbc, bookId, "COMPLETED");
        ApiAssertions.assertError(api.send("DELETE", base + "/cover", null, owner.accessToken()), 409, "INVALID_STATE");
    }

    // ───────── 도우미 ─────────

    /**
     * 두 쪽을 O 판정 → 검증 완료 → 워커가 쪽마다 page_mark·문단 하나씩, checks 3개(둘째 쪽 블록, 둘째 쪽, 책 전체)로 구조 v1.
     * 서버가 모르는 칸(futureField)도 넣는다: 워커를 서버보다 먼저 배포해도 읽혀야 한다
     */
    private long[] twoPageMetadataReview() {
        long p1 = TestPages.uploadOk(api, owner, bookId, 1).get("id").asLong();
        long p2 = TestPages.uploadOk(api, owner, bookId, 2).get("id").asLong();
        worker.processAllPageJobs();
        review(p1);
        review(p2);
        assertThat(post(owner, "/verify-complete", null).statusCode()).isEqualTo(202);
        String json = """
                {"biblio": {"title": "책", "author": null, "publisher": null, "publishedDate": null, "producedYear": 2026,
                            "producer": null, "needsCheck": []},
                 "blocks": [
                   %s, %s, %s, %s
                 ],
                 "futureField": {"from": "새 워커"},
                 "checks": [
                   {"pageId": %d, "seq": 0, "kind": "각주 표식 없음", "why": "쪽 끝에 두었다", "blockId": "b4"},
                   {"pageId": %d, "seq": 2, "kind": "그림 자리", "why": "그림이 든 쪽", "blockId": null},
                   {"pageId": null, "seq": null, "kind": "저자 없음", "why": "판권지에서 찾지 못함", "blockId": null}
                 ]}
                """.formatted(blockJson("b1", "page_mark", null), blockJson("b2", "paragraph", "첫 쪽 글"),
                blockJson("b3", "page_mark", null), blockJson("b4", "paragraph", "둘째 쪽 글"), p2, p2);
        worker.completeMetadata(worker.claim("METADATA").orElseThrow(), json);
        return new long[] {p1, p2};
    }

    private static String blockJson(String id, String type, String text) {
        return """
                {"id": "%s", "type": "%s", "level": null, "text": %s, "pageNo": null, "blank": false, "value": null,
                 "needsCheck": true, "editedByHuman": false}""".formatted(id, type, text == null ? "null" : "\"" + text + "\"");
    }

    private JsonNode metadata() {
        return ApiClient.json(api.get(base + "/metadata", owner.accessToken()));
    }

    private HttpResponse<String> putMetadata(int baseVersion, JsonNode document) {
        return api.send("PUT", base + "/metadata", "{\"baseVersion\":" + baseVersion + ",\"document\":" + document + "}",
                owner.accessToken());
    }

    private HttpResponse<String> reviewStructure(LoggedIn user, long pageId, boolean checked, int version) {
        return api.send("POST", TestPages.pagePath(pageId) + "/structure-review",
                ApiClient.body(Map.of("checked", checked, "metadataVersion", version)), user.accessToken());
    }

    private void review(long pageId) {
        assertThat(api.send("POST", TestPages.pagePath(pageId) + "/review", ApiClient.body(Map.of("result", "O")),
                owner.accessToken()).statusCode()).isEqualTo(200);
    }

    private HttpResponse<String> post(LoggedIn user, String path, Map<String, ?> body) {
        return api.send("POST", base + path, body == null ? null : ApiClient.body(body), user.accessToken());
    }
}
