package com.dayseye.server.support;

import com.dayseye.server.notification.service.MailGateway;
import com.dayseye.server.notification.service.MailMessage;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;

/** 테스트용 메일 발송기: 보낸 메일을 기억하고, 정해 둔 횟수만큼 일부러 실패한다 */
public class FakeMailGateway implements MailGateway {

    private final List<MailMessage> sent = new CopyOnWriteArrayList<>();
    private final AtomicInteger failuresLeft = new AtomicInteger();

    @Override
    public void send(MailMessage message) {
        if (failuresLeft.getAndUpdate(n -> Math.max(0, n - 1)) > 0) {
            throw new IllegalStateException("테스트용 발송 실패");
        }
        sent.add(message);
    }

    public List<MailMessage> sentTo(String email) {
        return sent.stream().filter(m -> m.to().equals(email)).toList();
    }

    public void failNext(int times) {
        failuresLeft.set(times);
    }
}
