package com.dayseye.server.support;

import static org.assertj.core.api.Assertions.assertThat;

import com.dayseye.server.TestcontainersConfiguration;
import com.dayseye.server.support.TestProjects.LoggedIn;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.http.HttpResponse;
import java.util.Map;
import javax.imageio.ImageIO;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.NoSuchBucketException;
import tools.jackson.databind.JsonNode;

/** 페이지 테스트 도우미: 실제로 읽을 수 있는 사진, 업로드, 버킷 준비 */
public final class TestPages {

    private TestPages() {
    }

    public static String pagesPath(long projectId) {
        return TestProjects.PROJECTS + "/" + projectId + "/pages";
    }

    public static String pagePath(long pageId) {
        return "/api/v1/pages/" + pageId;
    }

    public static void ensureBucket(S3Client s3) {
        try {
            s3.headBucket(b -> b.bucket(TestcontainersConfiguration.S3_BUCKET));
        } catch (NoSuchBucketException e) {
            s3.createBucket(b -> b.bucket(TestcontainersConfiguration.S3_BUCKET));
        }
    }

    /** 실제 jpg (썸네일을 만들 수 있는 사진) */
    public static byte[] jpeg(int width, int height) {
        return encode(width, height, "jpg");
    }

    public static byte[] png(int width, int height) {
        return encode(width, height, "png");
    }

    public static HttpResponse<String> upload(ApiClient api, String token, long projectId, int seq, String filename,
                                              String contentType, byte[] content) {
        return api.multipart("POST", pagesPath(projectId), token, Map.of("seq", String.valueOf(seq), "captureMode", "SINGLE"),
                "image", filename, contentType, content);
    }

    /** 업로드에 성공해야 하는 경우: PageSummary */
    public static JsonNode uploadOk(ApiClient api, LoggedIn owner, long projectId, int seq) {
        HttpResponse<String> response = upload(api, owner.accessToken(), projectId, seq, "p" + seq + ".jpg", "image/jpeg",
                jpeg(800, 1200));
        assertThat(response.statusCode()).as(response.body()).isEqualTo(201);
        return ApiClient.json(response);
    }

    public static HttpResponse<String> replace(ApiClient api, String token, long pageId, byte[] jpeg) {
        return api.multipart("PUT", pagePath(pageId) + "/image", token, Map.of("captureMode", "SINGLE"),
                "image", "retake.jpg", "image/jpeg", jpeg);
    }

    private static byte[] encode(int width, int height, String format) {
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = image.createGraphics();
        g.setColor(Color.WHITE);
        g.fillRect(0, 0, width, height);
        g.setColor(Color.BLACK);
        g.drawString("Day's eye", 10, 20);
        g.dispose();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try {
            ImageIO.write(image, format, out);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return out.toByteArray();
    }
}
