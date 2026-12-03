package com.dayseye.server.auth.service;

import com.dayseye.server.auth.domain.LocalCredential;
import com.dayseye.server.auth.dto.LoginRequest;
import com.dayseye.server.auth.dto.SignupRequest;
import com.dayseye.server.auth.dto.TokenResponse;
import com.dayseye.server.auth.repository.LocalCredentialRepository;
import com.dayseye.server.common.error.BusinessException;
import com.dayseye.server.common.error.ErrorCode;
import com.dayseye.server.common.security.JwtProvider;
import com.dayseye.server.common.util.UtcTime;
import com.dayseye.server.notification.domain.NotificationType;
import com.dayseye.server.notification.service.NotificationService;
import com.dayseye.server.user.domain.ApprovalStatus;
import com.dayseye.server.user.domain.User;
import com.dayseye.server.user.domain.UserRole;
import com.dayseye.server.user.dto.MeResponse;
import com.dayseye.server.user.repository.UserRepository;
import com.dayseye.server.user.service.UserService;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/** 가입, 로그인, 토큰 재발급, 로그아웃 */
@Service
@RequiredArgsConstructor
public class AuthService {

    private static final String LOGIN_ID_UNIQUE = "uk_local_credentials_login_id";
    private static final String EMAIL_UNIQUE = "uk_users_email";

    private final UserRepository userRepository;
    private final LocalCredentialRepository credentialRepository;
    private final PasswordChecker passwordChecker;
    private final JwtProvider jwtProvider;
    private final RefreshTokenService refreshTokenService;
    private final UserService userService;
    private final NotificationService notificationService;
    private final TransactionTemplate transaction;
    private final Clock clock;

    /**
     * 아이디 회원가입: users(PENDING) + local_credentials를 한 트랜잭션으로 만들고, 승인된 관리자 전원에게 메일.
     * 중복은 먼저 조회해서 알려 주고, 동시에 같은 값으로 가입해 조회를 통과한 경우는 DB 중복 제약 오류를 409로 바꾼다.
     * 오류를 트랜잭션 밖에서 바꿔야 하므로 @Transactional 대신 TransactionTemplate을 쓴다.
     */
    public MeResponse signup(SignupRequest request) {
        String passwordHash = passwordChecker.hash(request.password());
        try {
            return transaction.execute(status -> createAccount(request, passwordHash));
        } catch (DataIntegrityViolationException e) {
            throw duplicateError(e);
        }
    }

    private MeResponse createAccount(SignupRequest request, String passwordHash) {
        if (credentialRepository.existsByLoginId(request.loginId())) {
            throw BusinessException.withField(ErrorCode.LOGIN_ID_DUPLICATE, "loginId", "중복");
        }
        if (userRepository.existsByEmail(request.email())) {
            throw BusinessException.withField(ErrorCode.EMAIL_DUPLICATE, "email", "중복");
        }
        User user = userRepository.saveAndFlush(User.signUp(request.name(), request.email(), UtcTime.now(clock)));
        credentialRepository.saveAndFlush(LocalCredential.create(user.getId(), request.loginId(), passwordHash));

        for (User admin : userRepository.findAllByApprovalStatusAndRoleAndWithdrawnAtIsNull(ApprovalStatus.APPROVED, UserRole.ADMIN)) {
            notificationService.send(NotificationType.SIGNUP_REQUEST, admin.getId(), null,
                    AuthMails.signupRequest(admin.getEmail(), user, request.loginId()));
        }
        return MeResponse.of(user, request.loginId(), List.of());
    }

    private static RuntimeException duplicateError(DataIntegrityViolationException e) {
        String message = String.valueOf(e.getMostSpecificCause().getMessage());
        if (message.contains(LOGIN_ID_UNIQUE)) {
            return BusinessException.withField(ErrorCode.LOGIN_ID_DUPLICATE, "loginId", "중복");
        }
        if (message.contains(EMAIL_UNIQUE)) {
            return BusinessException.withField(ErrorCode.EMAIL_DUPLICATE, "email", "중복");
        }
        return e;
    }

    /**
     * 아이디 로그인.
     * 1) 아이디로 찾음 (없으면 더미 BCrypt 비교 후 401) → 2) 행 잠금 → 3) 잠금 확인·BCrypt 대조·실패 횟수 기록
     * → 4) 비밀번호가 맞은 뒤에 반려 확인 → 5) last_login_at 기록, 토큰 발급. 미승인(PENDING)도 토큰을 발급한다.
     * 실패 응답(401·423·403)을 던져도 실패 횟수 기록은 커밋한다 (noRollbackFor).
     */
    @Transactional(noRollbackFor = BusinessException.class)
    public TokenResponse login(LoginRequest request) {
        Optional<Long> userId = credentialRepository.findUserIdByLoginId(request.loginId());
        if (userId.isEmpty()) {
            passwordChecker.simulateCheck(request.password());
            throw new BusinessException(ErrorCode.INVALID_CREDENTIALS);
        }
        LocalDateTime now = UtcTime.now(clock);
        LocalCredential credential = credentialRepository.findForUpdate(userId.get())
                .orElseThrow(() -> new BusinessException(ErrorCode.INVALID_CREDENTIALS));

        switch (passwordChecker.check(credential, request.password(), now)) {
            case LOCKED -> throw new BusinessException(ErrorCode.ACCOUNT_LOCKED);
            case MISMATCHED -> throw new BusinessException(ErrorCode.INVALID_CREDENTIALS);
            case MATCHED -> {
            }
        }

        User user = userRepository.findById(userId.get())
                .orElseThrow(() -> new BusinessException(ErrorCode.INVALID_CREDENTIALS));
        if (user.isRejected()) {
            throw new BusinessException(ErrorCode.ACCOUNT_REJECTED);
        }
        user.recordLogin(now);
        return loginTokens(user);
    }

    /** 로그인 성공 응답: 새 리프레시 토큰 발급 + 액세스 토큰 + 내 정보 (아이디 로그인·소셜 로그인·소셜 가입 공통) */
    TokenResponse loginTokens(User user) {
        return tokenResponse(user, refreshTokenService.issue(user.getId()));
    }

    /**
     * 토큰 재발급: 받은 리프레시 토큰을 폐기하고 새로 발급 (회전). 만료·폐기·없는 토큰은 401 REFRESH_TOKEN_INVALID.
     * 반려된 사용자는 반려할 때 토큰이 전부 폐기되지만, 혹시 남아 있어도 재발급하지 않는다.
     */
    @Transactional
    public TokenResponse refresh(String rawRefreshToken) {
        RefreshTokenService.Rotation rotation = refreshTokenService.rotate(rawRefreshToken);
        User user = userRepository.findById(rotation.userId())
                .filter(u -> !u.isRejected())
                .orElseThrow(() -> new BusinessException(ErrorCode.REFRESH_TOKEN_INVALID));
        return tokenResponse(user, rotation.newToken());
    }

    /** 로그아웃: 그 리프레시 토큰만 폐기 (다른 기기는 유지). 이미 폐기됐거나 없는 토큰이어도 성공 */
    public void logout(String rawRefreshToken) {
        refreshTokenService.revoke(rawRefreshToken);
    }

    private TokenResponse tokenResponse(User user, RefreshTokenService.IssuedRefreshToken refreshToken) {
        return new TokenResponse(
                jwtProvider.issueAccessToken(user.getId()),
                jwtProvider.accessTokenTtlSeconds(),
                refreshToken.token(),
                refreshToken.expiresInSeconds(),
                userService.toMe(user));
    }
}
