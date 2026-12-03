package com.dayseye.server;

import com.dayseye.server.support.FakeIdentityProvider;
import com.dayseye.server.support.FakeNationalLibrary;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.test.context.DynamicPropertyRegistrar;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.mysql.MySQLContainer;
import org.testcontainers.utility.DockerImageName;

/**
 * 테스트용 컨테이너: MySQL 8.4(운영 RDS·로컬과 같은 버전, 세션 시간대 UTC)와 RustFS(로컬 S3와 같은 이미지).
 * 같은 설정을 쓰는 테스트끼리 컨테이너를 함께 쓴다.
 */
@TestConfiguration(proxyBeanMethods = false)
public class TestcontainersConfiguration {

    public static final String S3_BUCKET = "days-eye-test";
    private static final String S3_ACCESS_KEY = "testadmin";
    private static final String S3_SECRET_KEY = "testadmin123";

    @Bean
    @ServiceConnection
    MySQLContainer mysqlContainer() {
        return new MySQLContainer(DockerImageName.parse("mysql:8.4"))
                .withUrlParam("connectionTimeZone", "UTC")
                .withUrlParam("forceConnectionTimeZoneToSession", "true");
    }

    @Bean
    GenericContainer<?> rustfsContainer() {
        return new GenericContainer<>(DockerImageName.parse("rustfs/rustfs:1.0.4"))
                .withEnv("RUSTFS_ACCESS_KEY", S3_ACCESS_KEY)
                .withEnv("RUSTFS_SECRET_KEY", S3_SECRET_KEY)
                .withExposedPorts(9000)
                .waitingFor(Wait.forHttp("/health").forPort(9000));
    }

    /** 컨테이너가 뜬 뒤의 주소를 설정에 넣는다. 메일 재시도 간격은 테스트가 빨리 끝나도록 짧게, 복구 스케줄러는 끔 */
    @Bean
    DynamicPropertyRegistrar testProperties(@Qualifier("rustfsContainer") GenericContainer<?> rustfs) {
        return registry -> {
            registry.add("app.storage.endpoint", () -> "http://" + rustfs.getHost() + ":" + rustfs.getMappedPort(9000));
            registry.add("app.storage.access-key", () -> S3_ACCESS_KEY);
            registry.add("app.storage.secret-key", () -> S3_SECRET_KEY);
            registry.add("app.storage.bucket", () -> S3_BUCKET);
            registry.add("app.mail.retry-backoff", () -> "10ms");
            // 복구 스케줄러가 테스트 도중 끼어들지 않도록 끄고, 테스트에서 recoverOnce()를 직접 부른다
            registry.add("app.jobs.recovery-enabled", () -> "false");
            // 국립중앙도서관 API는 가짜 서버로 (실제 키·네트워크 없이). 시간 초과 검사가 빨리 끝나게 응답 제한 1초
            registry.add("app.catalog.nl-key", () -> "test-key");
            registry.add("app.catalog.seoji-url", () -> FakeNationalLibrary.instance().url("/seoji"));
            registry.add("app.catalog.search-url", () -> FakeNationalLibrary.instance().url("/search"));
            registry.add("app.catalog.read-timeout", () -> "1s");
            // 구글·애플 공개키는 가짜 서버로. 키 교체 시험을 위해 다시 받기 간격 0
            FakeIdentityProvider idp = FakeIdentityProvider.instance();
            registry.add("app.social.google.client-ids", () -> FakeIdentityProvider.GOOGLE_WEB + "," + FakeIdentityProvider.GOOGLE_IOS);
            registry.add("app.social.google.jwks-url", () -> idp.url("/google/keys"));
            registry.add("app.social.apple.client-ids", () -> FakeIdentityProvider.APPLE_BUNDLE + "," + FakeIdentityProvider.APPLE_SERVICES);
            registry.add("app.social.apple.jwks-url", () -> idp.url("/apple/keys"));
            registry.add("app.social.apple.android-package", () -> FakeIdentityProvider.ANDROID_PACKAGE);
            registry.add("app.social.keys-min-refresh", () -> "0s");
        };
    }
}
