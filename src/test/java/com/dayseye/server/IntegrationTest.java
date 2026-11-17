package com.dayseye.server;

import com.dayseye.server.support.TestMailConfiguration;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;

/**
 * 통합 테스트 공통 설정: 실제 서버(임의 포트) + Testcontainers(MySQL, RustFS) + 테스트용 메일 발송기.
 * 같은 설정을 쓰는 테스트끼리 스프링 컨텍스트와 컨테이너를 함께 쓴다.
 */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import({TestcontainersConfiguration.class, TestMailConfiguration.class})
public @interface IntegrationTest {
}
