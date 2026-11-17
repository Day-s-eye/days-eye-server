package com.dayseye.server.notification.service;

/** 보낼 메일 한 통 (받는 사람 1명). 본문은 DB에 저장하지 않는다 */
public record MailMessage(String to, String subject, String body) {
}
