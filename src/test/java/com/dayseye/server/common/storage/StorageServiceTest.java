package com.dayseye.server.common.storage;

import static org.assertj.core.api.Assertions.assertThat;

import com.dayseye.server.IntegrationTest;
import com.dayseye.server.TestcontainersConfiguration;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.OffsetDateTime;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.NoSuchBucketException;

/** RustFS(로컬 S3)에 올리고, 5분짜리 presigned URL로 내려받는다 */
@IntegrationTest
class StorageServiceTest {

    @Autowired
    StorageService storage;
    @Autowired
    S3Client s3Client;

    @BeforeEach
    void createBucket() {
        try {
            s3Client.headBucket(b -> b.bucket(TestcontainersConfiguration.S3_BUCKET));
        } catch (NoSuchBucketException e) {
            s3Client.createBucket(b -> b.bucket(TestcontainersConfiguration.S3_BUCKET));
        }
    }

    @Test
    void 올린_파일을_presigned_URL로_내려받는다() throws Exception {
        byte[] content = "표지 이미지 대신 쓰는 테스트 내용".getBytes(StandardCharsets.UTF_8);
        storage.put("projects/1/cover.jpg", content, "image/jpeg");

        StorageService.PresignedUrl presigned = storage.presignGet("projects/1/cover.jpg");
        HttpResponse<byte[]> response = HttpClient.newHttpClient().send(
                HttpRequest.newBuilder(URI.create(presigned.url())).GET().build(), HttpResponse.BodyHandlers.ofByteArray());

        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.body()).isEqualTo(content);
        assertThat(presigned.url()).contains("X-Amz-Expires=300");
        assertThat(Duration.between(OffsetDateTime.now(), presigned.expiresAt()).toSeconds()).isBetween(290L, 300L);
        assertThat(presigned.expiresAt().getOffset().getTotalSeconds()).isEqualTo(9 * 3600);
    }

    @Test
    void 서명을_바꾼_URL로는_내려받을_수_없다() throws Exception {
        storage.put("projects/1/secret.txt", "비공개".getBytes(StandardCharsets.UTF_8), "text/plain");
        // 서명 길이는 그대로 두고 마지막 글자만 바꾼다 (누군가 URL을 고쳐 쓰는 경우)
        String original = storage.presignGet("projects/1/secret.txt").url();
        char last = original.charAt(original.length() - 1);
        String url = original.substring(0, original.length() - 1) + (last == '0' ? '1' : '0');

        HttpResponse<String> response = HttpClient.newHttpClient().send(
                HttpRequest.newBuilder(URI.create(url)).GET().build(), HttpResponse.BodyHandlers.ofString());

        assertThat(response.statusCode()).isEqualTo(403);
    }

    @Test
    void 지운_파일은_더_이상_내려받을_수_없다() throws Exception {
        storage.put("projects/1/old.jpg", new byte[] {1, 2, 3}, "image/jpeg");
        storage.delete("projects/1/old.jpg");

        HttpResponse<String> response = HttpClient.newHttpClient().send(
                HttpRequest.newBuilder(URI.create(storage.presignGet("projects/1/old.jpg").url())).GET().build(),
                HttpResponse.BodyHandlers.ofString());

        assertThat(response.statusCode()).isEqualTo(404);
    }
}
