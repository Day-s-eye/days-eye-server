package com.dayseye.server.notification.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Component;

/** 운영 전용: Gmail SMTP(587, STARTTLS)로 보낸다. 계정·앱 비밀번호는 .env의 MAIL_USERNAME, MAIL_PASSWORD */
@Component
@Profile("prod")
public class SmtpMailGateway implements MailGateway {

    private final JavaMailSender mailSender;
    private final String from;

    public SmtpMailGateway(JavaMailSender mailSender, @Value("${spring.mail.username}") String from) {
        this.mailSender = mailSender;
        this.from = from;
    }

    @Override
    public void send(MailMessage message) {
        SimpleMailMessage mail = new SimpleMailMessage();
        mail.setFrom(from);
        mail.setTo(message.to());
        mail.setSubject(message.subject());
        mail.setText(message.body());
        mailSender.send(mail);
    }
}
