package com.dayseye.server.page;

import static org.assertj.core.api.Assertions.assertThat;

import com.dayseye.server.IntegrationTest;
import com.dayseye.server.support.ApiClient;
import com.dayseye.server.support.FakeWorker;
import com.dayseye.server.support.TestPages;
import com.dayseye.server.support.TestProjects;
import com.dayseye.server.support.TestProjects.LoggedIn;
import com.dayseye.server.user.domain.UserRole;
import java.net.http.HttpResponse;
import java.util.ArrayList;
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
import tools.jackson.databind.JsonNode;

/** GET /pages/{pageId}의 wordConfidences: OCR 메타의 낱말 신뢰도를 latestText 위치로 */
@IntegrationTest
class PageWordConfidenceApiTest {

    private static final String OCR = "어린 왕자는\n별에서 왔다.";
    private static final String META = """
            {"engine": "gcv", "words": [["어린", 0.99], ["왕자는", 0.62], ["별에서", 0.81], ["왔다.", 0.95]]}
            """;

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
        bookId = TestProjects.book(api, owner, "낱말 신뢰도");
        pageId = TestPages.uploadOk(api, owner, bookId, 1).get("id").asLong();
        worker = new FakeWorker(jdbc, new TransactionTemplate(transactionManager), s3Client, "fake-words", bookId);
    }

    @Test
    void OCR_교열_사람_수정을_거치며_바뀐_낱말은_빠지고_나머지는_새_자리로() {
        assertThat(detail().get("wordConfidences")).isEmpty(); // OCR 전

        worker.completeOcr(worker.claim("OCR").orElseThrow(), OCR, "1", META);
        assertThat(marked(detail())).containsExactly("어린=0.99", "왕자는=0.62", "별에서=0.81", "왔다.=0.95");

        worker.completeProofread(worker.claim("PROOFREAD").orElseThrow(), "어린 왕자가\n별에서 왔다.");
        assertThat(marked(detail())).containsExactly("어린=0.99", "별에서=0.81", "왔다.=0.95");

        int version = detail().get("latestText").get("version").asInt();
        HttpResponse<String> corrected = api.send("POST", TestPages.pagePath(pageId) + "/texts",
                ApiClient.body(Map.of("baseVersion", version, "content", "그 어린 왕자가\n별에서 왔다!")), owner.accessToken());
        assertThat(corrected.statusCode()).as(corrected.body()).isEqualTo(201);
        JsonNode page = detail();
        assertThat(marked(page)).containsExactly("어린=0.99", "별에서=0.81");
        assertThat(page.get("wordConfidences").get(0).get("start").asInt()).isEqualTo(2);
    }

    @Test
    void 메타가_없거나_읽을_수_없으면_빈_목록이고_상세는_그대로() {
        worker.completeOcr(worker.claim("OCR").orElseThrow(), OCR, "1", "{깨진 json");
        HttpResponse<String> broken = api.get(TestPages.pagePath(pageId), owner.accessToken());
        assertThat(broken.statusCode()).isEqualTo(200);
        assertThat(ApiClient.json(broken).get("wordConfidences")).isEmpty();

        long other = TestPages.uploadOk(api, owner, bookId, 2).get("id").asLong();
        worker.processAllPageJobs(); // 메타 없이
        assertThat(ApiClient.json(api.get(TestPages.pagePath(other), owner.accessToken())).get("wordConfidences")).isEmpty();
    }

    @Test
    void 다시_찍으면_새_사진의_OCR만_쓴다() {
        worker.completeOcr(worker.claim("OCR").orElseThrow(), OCR, "1", META);
        assertThat(detail().get("wordConfidences")).hasSize(4);

        HttpResponse<String> replaced = TestPages.replace(api, owner.accessToken(), pageId, TestPages.jpeg(40, 60));
        assertThat(replaced.statusCode()).as(replaced.body()).isEqualTo(200);
        assertThat(detail().get("wordConfidences")).isEmpty();

        worker.completeOcr(worker.claim("OCR").orElseThrow(), "새 사진 글", "1", """
                {"words": [["새", 0.5], ["사진", 0.75], ["글", 0.88]]}
                """);
        assertThat(marked(detail())).containsExactly("새=0.5", "사진=0.75", "글=0.88");
    }

    private JsonNode detail() {
        HttpResponse<String> response = api.get(TestPages.pagePath(pageId), owner.accessToken());
        assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
        return ApiClient.json(response);
    }

    /** latestText에서 표시된 낱말 = 신뢰도 */
    private static List<String> marked(JsonNode page) {
        String content = page.get("latestText").get("content").asString();
        List<String> result = new ArrayList<>();
        for (JsonNode w : page.get("wordConfidences")) {
            result.add(content.substring(w.get("start").asInt(), w.get("end").asInt()) + "=" + w.get("confidence").asDouble());
        }
        return result;
    }
}
