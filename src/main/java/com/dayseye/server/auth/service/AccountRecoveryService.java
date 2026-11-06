package com.dayseye.server.auth.service;

import com.dayseye.server.auth.domain.CodePurpose;
import com.dayseye.server.auth.domain.EmailCode;
import com.dayseye.server.auth.domain.LocalCredential;
import com.dayseye.server.auth.dto.EmailCodeRequest;
import com.dayseye.server.auth.dto.EmailCodeResponse;
import com.dayseye.server.auth.dto.FindLoginIdResponse;
import com.dayseye.server.auth.dto.ResetPasswordRequest;
import com.dayseye.server.auth.dto.VerifyCodeRequest;
import com.dayseye.server.auth.repository.EmailCodeRepository;
import com.dayseye.server.auth.repository.LocalCredentialRepository;
import com.dayseye.server.common.error.BusinessException;
import com.dayseye.server.common.error.ErrorCode;
import com.dayseye.server.common.util.TokenHasher;
import com.dayseye.server.common.util.UtcTime;
import com.dayseye.server.notification.domain.NotificationType;
import com.dayseye.server.notification.service.NotificationService;
import com.dayseye.server.user.domain.User;
import com.dayseye.server.user.repository.UserRepository;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDateTime;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 계정 복구: 인증 코드 발송, 아이디 찾기, 비밀번호 재설정.
 * 코드 규칙 (명세 findLoginId·resetPassword 설명)
 * - 그 용도로 가장 최근에 발급한 코드만 유효. 없거나 이미 쓴 코드는 CODE_MISMATCH
 * - 틀린 입력 5회까지 CODE_MISMATCH, 그 뒤로는 맞아도 CODE_ATTEMPTS_EXCEEDED. 10분이 지나면 CODE_EXPIRED
 * - 코드 행을 FOR UPDATE로 잠그고 확인하므로 동시에 제출해도 한 번만 사용된다
 */
@Service
@RequiredArgsConstructor
public class AccountRecoveryService {

    private static final SecureRandom RANDOM = new SecureRandom();
    private static final Duration DAILY_WINDOW = Duration.ofHours(24);

    private final UserRepository userRepository;
    private final LocalCredentialRepository credentialRepository;
    private final EmailCodeRepository codeRepository;
    private final PasswordChecker passwordChecker;
    private final RefreshTokenService refreshTokenService;
    private final NotificationService notificationService;
    private final AuthProperties properties;
    private final Clock clock;

    /**
     * 6자리 코드를 만들어 해시만 저장하고 메일로 보낸다.
     * 사용자 행을 잠근 뒤 횟수를 세므로, 같은 이메일로 동시에 요청해도 코드는 하나만 발급된다.
     */
    @Transactional
    public EmailCodeResponse sendEmailCode(EmailCodeRequest request) {
        User user = userRepository.findForUpdateByEmail(request.email())
                .orElseThrow(() -> new BusinessException(ErrorCode.EMAIL_NOT_FOUND));
        if (!credentialRepository.existsById(user.getId())) {
            throw new BusinessException(ErrorCode.NO_LOCAL_ACCOUNT);
        }
        LocalDateTime now = UtcTime.now(clock);
        if (codeRepository.existsByEmailAndPurposeAndCreatedAtAfter(
                request.email(), request.purpose(), now.minus(properties.codeResendInterval()))) {
            throw new BusinessException(ErrorCode.TOO_MANY_REQUESTS);
        }
        if (codeRepository.countByEmailAndCreatedAtAfter(request.email(), now.minus(DAILY_WINDOW))
                >= properties.codeDailyLimit()) {
            throw new BusinessException(ErrorCode.TOO_MANY_REQUESTS);
        }

        String code = "%06d".formatted(RANDOM.nextInt(1_000_000));
        codeRepository.save(EmailCode.issue(request.email(), request.purpose(), TokenHasher.sha256Hex(code), now,
                now.plus(properties.codeTtl())));
        notificationService.send(NotificationType.EMAIL_CODE, user.getId(), null,
                AuthMails.code(request.email(), request.purpose(), code, properties.codeTtl()));
        return new EmailCodeResponse(properties.codeTtl().toSeconds());
    }

    /**
     * 아이디 찾기: 코드를 확인하고 아이디 전체는 메일로, 화면에는 가린 아이디만.
     * 코드를 틀려 오류로 끝나도 시도 횟수는 커밋한다 (noRollbackFor).
     */
    @Transactional(noRollbackFor = BusinessException.class)
    public FindLoginIdResponse findLoginId(VerifyCodeRequest request) {
        useCode(request.email(), CodePurpose.FIND_ID, request.code());
        User user = userRepository.findByEmail(request.email()).orElseThrow(AccountRecoveryService::codeMismatch);
        String loginId = credentialRepository.findLoginIdByUserId(user.getId())
                .orElseThrow(AccountRecoveryService::codeMismatch);
        notificationService.send(NotificationType.EMAIL_CODE, user.getId(), null,
                AuthMails.loginIdNotice(request.email(), loginId));
        return FindLoginIdResponse.of(loginId);
    }

    /**
     * 비밀번호 재설정: (새 비밀번호 규칙은 입력 검증에서 먼저 확인) → 코드 확인 → 비밀번호 교체, 잠금·실패 횟수 초기화
     * → 그 사용자의 리프레시 토큰 전부 폐기 (모든 기기 로그아웃).
     */
    @Transactional(noRollbackFor = BusinessException.class)
    public void resetPassword(ResetPasswordRequest request) {
        useCode(request.email(), CodePurpose.RESET_PW, request.code());
        User user = userRepository.findByEmail(request.email()).orElseThrow(AccountRecoveryService::codeMismatch);
        LocalCredential credential = credentialRepository.findForUpdate(user.getId())
                .orElseThrow(AccountRecoveryService::codeMismatch);
        credential.changePassword(passwordChecker.hash(request.newPassword()));
        refreshTokenService.revokeAll(user.getId());
    }

    /** 코드를 확인하고 사용 처리한다. 틀리면 시도 횟수 +1 후 예외 */
    private void useCode(String email, CodePurpose purpose, String rawCode) {
        LocalDateTime now = UtcTime.now(clock);
        EmailCode code = codeRepository.findFirstByEmailAndPurposeOrderByIdDesc(email, purpose)
                .orElseThrow(AccountRecoveryService::codeMismatch);
        if (code.isUsed()) {
            throw codeMismatch();
        }
        if (code.getAttemptCount() >= properties.codeMaxAttempts()) {
            throw new BusinessException(ErrorCode.CODE_ATTEMPTS_EXCEEDED);
        }
        if (code.isExpired(now)) {
            throw new BusinessException(ErrorCode.CODE_EXPIRED);
        }
        if (!sameHash(TokenHasher.sha256Hex(rawCode), code.getCodeHash())) {
            code.recordWrongAttempt();
            throw codeMismatch();
        }
        code.markUsed(now);
    }

    private static boolean sameHash(String a, String b) {
        return MessageDigest.isEqual(a.getBytes(StandardCharsets.US_ASCII), b.getBytes(StandardCharsets.US_ASCII));
    }

    private static BusinessException codeMismatch() {
        return BusinessException.withField(ErrorCode.CODE_MISMATCH, "code", "불일치");
    }
}
