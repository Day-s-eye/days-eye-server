package com.dayseye.server.auth.service;

import com.dayseye.server.auth.domain.CodePurpose;
import com.dayseye.server.auth.domain.SocialProvider;
import com.dayseye.server.notification.service.MailMessage;
import com.dayseye.server.user.domain.User;
import java.time.Duration;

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

    /** 관리자에게: 구글·애플로 새 가입 신청 */
    static MailMessage socialSignupRequest(String adminEmail, User applicant, SocialProvider provider) {
        String method = provider == SocialProvider.GOOGLE ? "Google 계정" : "Apple 계정";
        return new MailMessage(adminEmail, PREFIX + "가입 승인 요청: " + applicant.getName(), """
                새 가입 신청이 있습니다.

                이름: %s
                가입 방법: %s
                이메일: %s

                관리자 화면에서 승인하거나 반려해 주세요.
                """.formatted(applicant.getName(), method, applicant.getEmail()));
    }

    /** 사용자에게: 계정 복구 인증 코드 */
    static MailMessage code(String email, CodePurpose purpose, String code, Duration ttl) {
        String title = purpose == CodePurpose.FIND_ID ? "아이디 찾기" : "비밀번호 재설정";
        return new MailMessage(email, PREFIX + title + " 인증 코드", """
                인증 코드: %s

                %d분 안에 입력해 주세요.
                요청하지 않았다면 이 메일을 무시해 주세요.
                """.formatted(code, ttl.toMinutes()));
    }

    /** 사용자에게: 아이디 찾기 결과 (화면에는 가린 아이디만 보여 주고 전체는 메일로) */
    static MailMessage loginIdNotice(String email, String loginId) {
        return new MailMessage(email, PREFIX + "아이디 안내", """
                가입하신 아이디는 %s 입니다.

                로그인 화면에서 이 아이디로 로그인해 주세요.
                """.formatted(loginId));
    }
}
