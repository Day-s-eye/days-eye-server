package com.dayseye.server.notification.service;

/**
 * 실제 발송 수단. 로컬은 로그로 출력(LoggingMailGateway), 운영은 Gmail SMTP(SmtpMailGateway).
 * 실패하면 예외를 던진다 (MailDispatcher가 다시 시도).
 */
public interface MailGateway {

    void send(MailMessage message);
}
