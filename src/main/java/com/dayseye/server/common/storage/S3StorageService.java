package com.dayseye.server.common.storage;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.time.temporal.ChronoUnit;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;
import software.amazon.awssdk.services.s3.presigner.model.GetObjectPresignRequest;

@Service
@RequiredArgsConstructor
public class S3StorageService implements StorageService {

    private final S3Client s3Client;
    private final S3Presigner s3Presigner;
    private final StorageProperties properties;
    private final Clock clock;

    @Override
    public void put(String key, byte[] content, String contentType) {
        s3Client.putObject(request -> request.bucket(properties.bucket()).key(key).contentType(contentType),
                RequestBody.fromBytes(content));
    }

    @Override
    public void delete(String key) {
        s3Client.deleteObject(request -> request.bucket(properties.bucket()).key(key));
    }

    @Override
    public byte[] get(String key) {
        return s3Client.getObjectAsBytes(request -> request.bucket(properties.bucket()).key(key)).asByteArray();
    }

    @Override
    public PresignedUrl presignGet(String key) {
        return presign(key, null);
    }

    @Override
    public PresignedUrl presignDownload(String key, String fileName) {
        String encoded = URLEncoder.encode(fileName, StandardCharsets.UTF_8).replace("+", "%20");
        return presign(key, "attachment; filename*=UTF-8''" + encoded);
    }

    private PresignedUrl presign(String key, String contentDisposition) {
        OffsetDateTime expiresAt = OffsetDateTime.now(clock).plus(properties.presignTtl()).truncatedTo(ChronoUnit.SECONDS);
        GetObjectPresignRequest request = GetObjectPresignRequest.builder()
                .signatureDuration(properties.presignTtl())
                .getObjectRequest(get -> get.bucket(properties.bucket()).key(key).responseContentDisposition(contentDisposition))
                .build();
        return new PresignedUrl(s3Presigner.presignGetObject(request).url().toString(), expiresAt);
    }
}
