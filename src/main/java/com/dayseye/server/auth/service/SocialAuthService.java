package com.dayseye.server.auth.service;

import com.dayseye.server.auth.domain.SocialAccount;
import com.dayseye.server.auth.domain.SocialProvider;
import com.dayseye.server.auth.dto.SocialLoginRequest;
import com.dayseye.server.auth.dto.SocialLoginResponse;
import com.dayseye.server.auth.dto.SocialSignupRequest;
import com.dayseye.server.auth.dto.TokenResponse;
import com.dayseye.server.auth.repository.SocialAccountRepository;
import com.dayseye.server.common.error.BusinessException;
import com.dayseye.server.common.error.ErrorCode;
import com.dayseye.server.common.util.UtcTime;
import com.dayseye.server.notification.domain.NotificationType;
import com.dayseye.server.notification.service.NotificationService;
import com.dayseye.server.user.domain.ApprovalStatus;
import com.dayseye.server.user.domain.User;
import com.dayseye.server.user.domain.UserRole;
import com.dayseye.server.user.repository.UserRepository;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * 구글·애플 로그인과 첫 가입 (명세 socialLogin, socialSignup).
 * ID 토큰 확인(외부 공개키 조회 포함)은 트랜잭션 밖에서 하고, DB 작업만 한 트랜잭션으로 한다.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SocialAuthService {

    private static final String EMAIL_UNIQUE = "uk_users_email";
    private static final String SOCIAL_UNIQUE = "uk_social_accounts_provider_subject";
    private static final int NAME_MAX = 50;

    private final IdTokenVerifier verifier;
    private final SignupTokens signupTokens;
    private final SocialAccountRepository socialAccountRepository;
    private final UserRepository userRepository;
    private final AuthService authService;
    private final NotificationService notificationService;
    private final TransactionTemplate transaction;
    private final Clock clock;

    /**
     * 소셜 로그인. ID 토큰의 sub로 연결된 계정을 찾는다.
     * - 있으면 로그인 (반려된 계정은 403)
     * - 없고 같은 이메일의 기존 계정이 있으면: 제공자가 이메일 인증을 보장하면(email_verified) 그 계정에 연결 후 로그인, 아니면 409 EMAIL_DUPLICATE
     * - 둘 다 없으면 가입 토큰 (SIGNUP_REQUIRED). 이메일이 없거나 인증되지 않은 토큰으로는 가입할 수 없다 (401 SOCIAL_TOKEN_INVALID)
     * 같은 계정을 동시에 연결하다 중복 제약에 걸리면 한 번 더 찾는다 (먼저 연결한 쪽으로 로그인).
     */
    public SocialLoginResponse login(SocialProvider provider, SocialLoginRequest request) {
        IdTokenVerifier.Identity identity = verifier.verify(provider, request.idToken());
        try {
            return transaction.execute(status -> loginOrLink(identity, request.name()));
        } catch (DataIntegrityViolationException e) {
            return transaction.execute(status -> loginOrLink(identity, request.name()));
        }
    }

    private SocialLoginResponse loginOrLink(IdTokenVerifier.Identity identity, String requestName) {
        LocalDateTime now = UtcTime.now(clock);
        Optional<SocialAccount> linked = socialAccountRepository.findByProviderAndProviderSubject(identity.provider(), identity.subject());
        if (linked.isPresent()) {
            User user = userRepository.findForUpdateById(linked.get().getUserId())
                    .orElseThrow(() -> new BusinessException(ErrorCode.SOCIAL_TOKEN_INVALID));
            return SocialLoginResponse.loggedIn(logIn(user, now));
        }
        if (identity.email() == null) {
            throw new BusinessException(ErrorCode.SOCIAL_TOKEN_INVALID);
        }
        Optional<User> sameEmail = userRepository.findForUpdateByEmail(identity.email());
        if (sameEmail.isPresent()) {
            if (!identity.emailVerified()) {
                throw BusinessException.withField(ErrorCode.EMAIL_DUPLICATE, "email", "중복");
            }
            User user = sameEmail.get();
            if (user.isRejected()) {
                throw new BusinessException(ErrorCode.ACCOUNT_REJECTED);
            }
            socialAccountRepository.saveAndFlush(SocialAccount.link(user.getId(), identity.provider(), identity.subject()));
            log.info("소셜 계정 연결 userId={} provider={}", user.getId(), identity.provider());
            return SocialLoginResponse.loggedIn(logIn(user, now));
        }
        if (!identity.emailVerified()) {
            throw new BusinessException(ErrorCode.SOCIAL_TOKEN_INVALID);
        }
        String name = requestName != null && !requestName.isBlank() ? requestName.strip() : identity.name();
        return SocialLoginResponse.signupRequired(signupTokens.issue(identity), identity.email(), truncate(name));
    }

    private TokenResponse logIn(User user, LocalDateTime now) {
        if (user.isRejected()) {
            throw new BusinessException(ErrorCode.ACCOUNT_REJECTED);
        }
        user.recordLogin(now);
        return authService.loginTokens(user);
    }

    /**
     * 소셜 첫 가입: users(PENDING) + social_accounts, 승인된 관리자 전원에게 승인 요청 메일, 바로 토큰 발급 (승인 대기 화면용).
     * 그 사이 같은 소셜 계정이 연결됐으면 409 SOCIAL_ALREADY_LINKED, 같은 이메일이 가입됐으면 409 EMAIL_DUPLICATE.
     */
    public TokenResponse signup(SocialSignupRequest request) {
        SignupTokens.Pending pending = signupTokens.parse(request.signupToken());
        try {
            return transaction.execute(status -> createAccount(pending, request.name().strip()));
        } catch (DataIntegrityViolationException e) {
            String message = String.valueOf(e.getMostSpecificCause().getMessage());
            if (message.contains(SOCIAL_UNIQUE)) {
                throw new BusinessException(ErrorCode.SOCIAL_ALREADY_LINKED);
            }
            if (message.contains(EMAIL_UNIQUE)) {
                throw BusinessException.withField(ErrorCode.EMAIL_DUPLICATE, "email", "중복");
            }
            throw e;
        }
    }

    private TokenResponse createAccount(SignupTokens.Pending pending, String name) {
        if (socialAccountRepository.findByProviderAndProviderSubject(pending.provider(), pending.subject()).isPresent()) {
            throw new BusinessException(ErrorCode.SOCIAL_ALREADY_LINKED);
        }
        if (userRepository.existsByEmail(pending.email())) {
            throw BusinessException.withField(ErrorCode.EMAIL_DUPLICATE, "email", "중복");
        }
        LocalDateTime now = UtcTime.now(clock);
        User user = userRepository.saveAndFlush(User.signUp(name, pending.email(), now));
        socialAccountRepository.saveAndFlush(SocialAccount.link(user.getId(), pending.provider(), pending.subject()));
        user.recordLogin(now);

        for (User admin : userRepository.findAllByApprovalStatusAndRoleAndWithdrawnAtIsNull(ApprovalStatus.APPROVED, UserRole.ADMIN)) {
            notificationService.send(NotificationType.SIGNUP_REQUEST, admin.getId(), null,
                    AuthMails.socialSignupRequest(admin.getEmail(), user, pending.provider()));
        }
        return authService.loginTokens(user);
    }

    private static String truncate(String name) {
        if (name == null) {
            return null;
        }
        return name.length() <= NAME_MAX ? name : name.substring(0, NAME_MAX);
    }
}
