package com.dayseye.server.user.service;

import com.dayseye.server.auth.domain.LocalCredential;
import com.dayseye.server.auth.repository.LocalCredentialRepository;
import com.dayseye.server.auth.repository.SocialAccountRepository;
import com.dayseye.server.auth.service.PasswordChecker;
import com.dayseye.server.auth.service.RefreshTokenService;
import com.dayseye.server.common.error.BusinessException;
import com.dayseye.server.common.error.ErrorCode;
import com.dayseye.server.common.util.UtcTime;
import com.dayseye.server.user.domain.User;
import com.dayseye.server.user.dto.ChangePasswordRequest;
import com.dayseye.server.user.dto.MeResponse;
import com.dayseye.server.user.repository.UserRepository;
import java.time.Clock;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 로그인한 사용자 본인: 내 정보, 이름 수정, 비밀번호 변경 */
@Service
@RequiredArgsConstructor
public class UserService {

    private final UserRepository userRepository;
    private final LocalCredentialRepository credentialRepository;
    private final SocialAccountRepository socialAccountRepository;
    private final PasswordChecker passwordChecker;
    private final RefreshTokenService refreshTokenService;
    private final Clock clock;

    @Transactional(readOnly = true)
    public MeResponse getMe(long userId) {
        User user = userRepository.findById(userId).orElseThrow(() -> new BusinessException(ErrorCode.TOKEN_INVALID));
        return toMe(user);
    }

    /** 이름 수정: 앞뒤 공백을 지우고 저장한다. 승인된 사용자만 (승인 게이트가 막음) */
    @Transactional
    public MeResponse rename(long userId, String name) {
        User user = userRepository.findForUpdateById(userId).orElseThrow(() -> new BusinessException(ErrorCode.TOKEN_INVALID));
        user.rename(name.strip());
        return toMe(user);
    }

    /** 내 정보 응답: 아이디(아이디 가입자만)와 연결된 소셜 계정을 함께 읽는다 */
    @Transactional(readOnly = true)
    public MeResponse toMe(User user) {
        return MeResponse.of(user,
                credentialRepository.findLoginIdByUserId(user.getId()).orElse(null),
                socialAccountRepository.findProvidersByUserId(user.getId()));
    }

    /**
     * 비밀번호 변경: 현재 비밀번호 확인 → 새 비밀번호로 교체 → 이 사용자의 리프레시 토큰 전부 폐기 (다시 로그인 필요).
     * 현재 비밀번호를 틀리면 로그인 실패 횟수에 합산하고 5번째부터 423. 실패 기록은 오류 응답이어도 커밋한다.
     * 이미 발급된 액세스 토큰은 만료(최대 30분)까지 유효하다.
     */
    @Transactional(noRollbackFor = BusinessException.class)
    public void changePassword(long userId, ChangePasswordRequest request) {
        LocalCredential credential = credentialRepository.findForUpdate(userId)
                .orElseThrow(() -> new BusinessException(ErrorCode.NO_LOCAL_ACCOUNT));
        switch (passwordChecker.check(credential, request.currentPassword(), UtcTime.now(clock))) {
            case LOCKED -> throw new BusinessException(ErrorCode.ACCOUNT_LOCKED);
            case MISMATCHED -> throw BusinessException.withField(
                    ErrorCode.CURRENT_PASSWORD_MISMATCH, "currentPassword", "불일치");
            case MATCHED -> {
            }
        }
        credential.changePassword(passwordChecker.hash(request.newPassword()));
        refreshTokenService.revokeAll(userId);
    }
}
