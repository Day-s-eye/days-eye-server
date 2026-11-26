package com.dayseye.server.project;

import static com.dayseye.server.support.ApiAssertions.assertError;
import static org.assertj.core.api.Assertions.assertThat;

import com.dayseye.server.IntegrationTest;
import com.dayseye.server.TestcontainersConfiguration;
import com.dayseye.server.support.ApiClient;
import com.dayseye.server.support.TestAccounts;
import com.dayseye.server.support.TestAccounts.Account;
import com.dayseye.server.support.TestProjects;
import java.net.http.HttpResponse;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.env.Environment;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.NoSuchBucketException;
import tools.jackson.databind.JsonNode;

/**
 * 4단계 완료 기준을 API만으로: 가입 → 관리자 승인 → 로그인 → 프로젝트 생성 → 책 추가 → 목록 → 상세 → 수정 → 표지 → 책 삭제 → 프로젝트 삭제.
 * 승인은 DB가 아니라 관리자 API(첫 관리자 계정)로 한다.
 */
@IntegrationTest
class ProjectFlowTest {

    @Autowired
    Environment environment;
    @Autowired
    S3Client s3Client;

    @Test
    void 가입부터_프로젝트_삭제까지() {
        try {
            s3Client.headBucket(b -> b.bucket(TestcontainersConfiguration.S3_BUCKET));
        } catch (NoSuchBucketException e) {
            s3Client.createBucket(b -> b.bucket(TestcontainersConfiguration.S3_BUCKET));
        }
        ApiClient api = new ApiClient(environment);

        // 1) 가입 → 2) 첫 관리자가 승인 대기 목록에서 찾아 제작 담당자로 승인
        Account account = TestAccounts.signUp(api);
        String adminToken = ApiClient.json(TestAccounts.login(api, "admin", "Admin1234!")).get("accessToken").asString();
        JsonNode pending = ApiClient.json(api.get("/api/v1/admin/users?q=" + account.loginId(), adminToken));
        assertThat(pending.get("items").get(0).get("id").asLong()).isEqualTo(account.userId());
        HttpResponse<String> approved = api.send("POST", "/api/v1/admin/users/" + account.userId() + "/approve",
                ApiClient.body(Map.of("role", "PRODUCER", "org", "강서점자도서관")), adminToken);
        assertThat(approved.statusCode()).isEqualTo(200);

        // 3) 로그인 → 4) 프로젝트 생성 → 5) 책 두 권 추가
        String token = TestAccounts.loginOk(api, account).get("accessToken").asString();
        HttpResponse<String> created = api.send("POST", TestProjects.PROJECTS, ApiClient.body(Map.of("name", "어린왕자 시리즈")), token);
        assertThat(created.statusCode()).isEqualTo(201);
        long projectId = ApiClient.json(created).get("id").asLong();
        String projectPath = TestProjects.PROJECTS + "/" + projectId;
        HttpResponse<String> added = api.send("POST", projectPath + "/books", ApiClient.body(Map.of("title", "어린 왕자")), token);
        assertThat(added.statusCode()).isEqualTo(201);
        long bookId = ApiClient.json(added).get("id").asLong();
        String bookPath = TestProjects.BOOKS + "/" + bookId;
        api.send("POST", projectPath + "/books", ApiClient.body(Map.of("title", "어린 왕자 2")), token);

        // 6) 목록 → 7) 상세(책 목록) → 8) 책 수정 (status는 거부)
        JsonNode list = ApiClient.json(api.get(TestProjects.PROJECTS, token));
        assertThat(list.get("totalCount").asLong()).isEqualTo(1);
        assertThat(list.get("items").get(0).get("bookCount").asInt()).isEqualTo(2);
        JsonNode detail = ApiClient.json(api.get(projectPath, token));
        assertThat(detail.get("books").get(0).get("status").asString()).isEqualTo("CAPTURING");
        assertThat(ApiClient.json(api.get(bookPath, token)).get("status").asString()).isEqualTo("CAPTURING");
        assertError(api.send("PATCH", bookPath, "{\"status\":\"COMPLETED\"}", token), 400, "INVALID_INPUT");
        assertThat(ApiClient.json(api.send("PATCH", bookPath, "{\"author\":\"생텍쥐페리\"}", token)).get("author").asString())
                .isEqualTo("생텍쥐페리");

        // 9) 표지 업로드 → 10) 책 삭제 → 11) 프로젝트 삭제 (삭제 표시)
        assertThat(api.multipart("PUT", bookPath + "/cover", token, "image", "cover.png", "image/png", TestProjects.png())
                .statusCode()).isEqualTo(200);
        assertThat(api.send("DELETE", bookPath, null, token).statusCode()).isEqualTo(204);
        assertError(api.get(bookPath, token), 404, "BOOK_NOT_FOUND");
        assertThat(ApiClient.json(api.get(projectPath, token)).get("bookCount").asInt()).isOne();
        assertThat(api.send("DELETE", projectPath, null, token).statusCode()).isEqualTo(204);
        assertError(api.get(projectPath, token), 404, "PROJECT_NOT_FOUND");
    }
}
