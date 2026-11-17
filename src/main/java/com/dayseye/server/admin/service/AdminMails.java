package com.dayseye.server.admin.service;

import com.dayseye.server.notification.service.MailMessage;
import com.dayseye.server.user.domain.User;
import com.dayseye.server.user.domain.UserRole;

/** 가입 승인·반려 결과 메일 문구 */
final class AdminMails {

    private static final String PREFIX = "[Day's eye] ";

    private AdminMails() {
    }

    static MailMessage approved(User user) {
        return new MailMessage(user.getEmail(), PREFIX + "가입이 승인되었습니다", """
                %s님, 가입이 승인되었습니다.

                역할: %s
                소속: %s

                이제 로그인해서 이용할 수 있습니다.
                """.formatted(user.getName(), roleName(user.getRole()), user.getOrg()));
    }

    static MailMessage rejected(User user) {
        return new MailMessage(user.getEmail(), PREFIX + "가입이 반려되었습니다", """
                %s님, 가입 신청이 반려되었습니다.

                사유: %s

                문의할 내용이 있으면 소속 도서관 담당자에게 연락해 주세요.
                """.formatted(user.getName(), user.getRejectReason()));
    }

    private static String roleName(UserRole role) {
        return switch (role) {
            case PRODUCER -> "제작 담당자";
            case FINAL_REVIEWER -> "관장";
            case ADMIN -> "관리자";
        };
    }
}
