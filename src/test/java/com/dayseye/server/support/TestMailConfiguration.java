package com.dayseye.server.support;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

/** 통합 테스트에서는 로그 출력 대신 FakeMailGateway로 보낸다 */
@TestConfiguration(proxyBeanMethods = false)
public class TestMailConfiguration {

    @Bean
    @Primary
    FakeMailGateway fakeMailGateway() {
        return new FakeMailGateway();
    }
}
