package com.dayseye.server.notification.service;

import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/**
 * 로컬 전용: 메일을 보내지 않고 로그에 출력한다. 개발 중 인증 코드를 확인하려고 본문까지 찍는다.
 * 운영(prod)에서는 이 클래스가 쓰이지 않으므로 운영 로그에는 코드 원문이 남지 않는다.
 */
@Slf4j
@Component
@Profile("!prod")
public class LoggingMailGateway implements MailGateway {

    @Override
    public void send(MailMessage message) {
        log.info("[로컬 메일] 받는 사람={} 제목={}\n{}", message.to(), message.subject(), message.body());
    }
}
