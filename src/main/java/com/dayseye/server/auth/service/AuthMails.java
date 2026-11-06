package com.dayseye.server.auth.service;

import com.dayseye.server.notification.service.MailMessage;
import com.dayseye.server.user.domain.User;

/** 인증 관련 메일 문구. 비밀번호는 어떤 메일에도 넣지 않는다 */
final class AuthMails {

    private static final String PREFIX = "[Day's eye] ";

    private AuthMails() {
    }

    /** 관리자에게: 새 가입 신청 */
    static MailMessage signupRequest(String adminEmail, User applicant, String loginId) {
        return new MailMessage(adminEmail, PREFIX + "가입 승인 요청: " + applicant.getName(), """
                새 가입 신청이 있습니다.

                이름: %s
                아이디: %s
                이메일: %s

                관리자 화면에서 승인하거나 반려해 주세요.
                """.formatted(applicant.getName(), loginId, applicant.getEmail()));
    }
}
