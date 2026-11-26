package com.dayseye.server.project;

import static com.dayseye.server.support.ApiAssertions.assertError;
import static com.dayseye.server.support.ApiAssertions.eventually;
import static org.assertj.core.api.Assertions.assertThat;

import com.dayseye.server.IntegrationTest;
import com.dayseye.server.TestcontainersConfiguration;
import com.dayseye.server.support.ApiClient;
import com.dayseye.server.support.TestProjects;
import com.dayseye.server.support.TestProjects.LoggedIn;
import com.dayseye.server.user.domain.UserRole;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.env.Environment;
import org.springframework.jdbc.core.JdbcTemplate;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.NoSuchBucketException;
import software.amazon.awssdk.services.s3.model.NoSuchKeyException;
import tools.jackson.databind.JsonNode;

/** PUT /projects/{projectId}/cover: jpg·png 10MB 이하, 확장자와 매직 바이트 검사, 로컬 S3(RustFS)에 저장 */
@IntegrationTest
class ProjectCoverApiTest {

    @Autowired
    Environment environment;
    @Autowired
    JdbcTemplate jdbc;
    @Autowired
    S3Client s3Client;

    ApiClient api;
    LoggedIn owner;
    long projectId;
    String path;

    @BeforeEach
    void setUp() {
        try {
            s3Client.headBucket(b -> b.bucket(TestcontainersConfiguration.S3_BUCKET));
        } catch (NoSuchBucketException e) {
            s3Client.createBucket(b -> b.bucket(TestcontainersConfiguration.S3_BUCKET));
        }
        api = new ApiClient(environment);
        owner = TestProjects.user(api, jdbc, UserRole.PRODUCER);
        projectId = TestProjects.create(api, owner, "표지");
        path = TestProjects.PROJECTS + "/" + projectId + "/cover";
    }

    @Test
    void 올린_표지는_5분짜리_주소로_내려받을_수_있고_상세에도_나온다() throws Exception {
        byte[] jpeg = TestProjects.jpeg(2048);

        HttpResponse<String> response = upload("cover.jpg", "image/jpeg", jpeg);

        assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
        String coverUrl = ApiClient.json(response).get("coverUrl").asString();
        assertThat(coverUrl).contains("X-Amz-Expires=300");
        HttpResponse<byte[]> download = HttpClient.newHttpClient()
                .send(HttpRequest.newBuilder(URI.create(coverUrl)).build(), HttpResponse.BodyHandlers.ofByteArray());
        assertThat(download.body()).isEqualTo(jpeg);
        assertThat(jdbc.queryForObject("SELECT cover_key FROM projects WHERE id = ?", String.class, projectId))
                .isEqualTo("projects/" + projectId + "/cover.jpg");
        JsonNode detail = ApiClient.json(api.get(TestProjects.PROJECTS + "/" + projectId, owner.accessToken()));
        assertThat(detail.get("coverUrl").asString()).contains("projects/" + projectId + "/cover.jpg");
    }

    @Test
    void 형식이_바뀌어_키가_달라지면_예전_파일을_지운다() {
        assertThat(upload("cover.jpg", "image/jpeg", TestProjects.jpeg(100)).statusCode()).isEqualTo(200);

        assertThat(upload("cover.png", "image/png", TestProjects.png()).statusCode()).isEqualTo(200);

        assertThat(jdbc.queryForObject("SELECT cover_key FROM projects WHERE id = ?", String.class, projectId))
                .isEqualTo("projects/" + projectId + "/cover.png");
        eventually(() -> !exists("projects/" + projectId + "/cover.jpg"));
        assertThat(exists("projects/" + projectId + "/cover.png")).isTrue();
    }

    @Test
    void 확장자나_내용이_jpg_png가_아니면_400_INVALID_FILE() {
        byte[] text = "이미지가 아닙니다".getBytes(StandardCharsets.UTF_8);
        byte[] gif = "GIF89a....".getBytes(StandardCharsets.US_ASCII);

        assertInvalidFile(upload("cover.jpg", "image/jpeg", text));
        assertInvalidFile(upload("cover.jpg", "image/jpeg", TestProjects.png()));
        assertInvalidFile(upload("cover.gif", "image/gif", gif));
        assertInvalidFile(upload("cover.png", "image/png", new byte[0]));
    }

    @Test
    void 십MB까지는_올라가고_넘으면_400_INVALID_FILE() {
        assertThat(upload("big.jpg", "image/jpeg", TestProjects.jpeg(10 * 1024 * 1024 - 1024)).statusCode()).isEqualTo(200);

        assertInvalidFile(upload("too-big.jpg", "image/jpeg", TestProjects.jpeg(10 * 1024 * 1024 + 1)));
    }

    @Test
    void image_항목이_없으면_400() {
        HttpResponse<String> response = api.multipart("PUT", path, owner.accessToken(), "file", "cover.jpg", "image/jpeg",
                TestProjects.jpeg(10));

        JsonNode error = assertError(response, 400, "INVALID_INPUT");
        assertThat(error.get("fields").get(0).get("field").asString()).isEqualTo("image");
    }

    @Test
    void 주인만_올릴_수_있고_완료된_프로젝트는_409() {
        LoggedIn other = TestProjects.user(api, jdbc, UserRole.PRODUCER);
        assertError(api.multipart("PUT", path, other.accessToken(), "image", "c.jpg", "image/jpeg", TestProjects.jpeg(10)),
                403, "FORBIDDEN");

        TestProjects.setStatus(jdbc, projectId, "COMPLETED");
        assertError(upload("c.jpg", "image/jpeg", TestProjects.jpeg(10)), 409, "INVALID_STATE");
    }

    private HttpResponse<String> upload(String filename, String contentType, byte[] content) {
        return api.multipart("PUT", path, owner.accessToken(), "image", filename, contentType, content);
    }

    private boolean exists(String key) {
        try {
            s3Client.headObject(b -> b.bucket(TestcontainersConfiguration.S3_BUCKET).key(key));
            return true;
        } catch (NoSuchKeyException e) {
            return false;
        } catch (software.amazon.awssdk.services.s3.model.S3Exception e) {
            if (e.statusCode() == 404) {
                return false;
            }
            throw e;
        }
    }

    private static void assertInvalidFile(HttpResponse<String> response) {
        JsonNode error = assertError(response, 400, "INVALID_FILE");
        assertThat(error.get("fields").get(0).get("field").asString()).isEqualTo("image");
        assertThat(error.get("fields").get(0).get("reason").asString()).isEqualTo("jpg, png만 가능 (10MB 이하)");
    }
}
