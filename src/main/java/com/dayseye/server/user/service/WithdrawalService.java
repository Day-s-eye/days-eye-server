package com.dayseye.server.user.service;

import com.dayseye.server.auth.domain.LocalCredential;
import com.dayseye.server.auth.repository.EmailCodeRepository;
import com.dayseye.server.auth.repository.LocalCredentialRepository;
import com.dayseye.server.auth.repository.SocialAccountRepository;
import com.dayseye.server.auth.service.IdTokenVerifier;
import com.dayseye.server.auth.service.PasswordChecker;
import com.dayseye.server.auth.service.RefreshTokenService;
import com.dayseye.server.book.domain.Book;
import com.dayseye.server.book.repository.BookRepository;
import com.dayseye.server.common.error.BusinessException;
import com.dayseye.server.common.error.ErrorCode;
import com.dayseye.server.common.security.AuthUser;
import com.dayseye.server.common.util.UtcTime;
import com.dayseye.server.job.service.JobService;
import com.dayseye.server.notification.repository.NotificationLogRepository;
import com.dayseye.server.project.domain.Project;
import com.dayseye.server.project.repository.ProjectRepository;
import com.dayseye.server.user.domain.User;
import com.dayseye.server.user.domain.UserRole;
import com.dayseye.server.user.repository.UserRepository;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 회원 탈퇴 (DELETE /users/me, 2026-11-27 결정). 한 트랜잭션으로:
 * 1. 본인 확인: 아이디 가입자는 비밀번호(틀리면 로그인 실패 횟수에 합산, 실패 기록은 오류 응답이어도 커밋),
 *    구글·애플로만 가입한 사람은 방금 받은 ID 토큰(이 계정에 연결된 소셜 계정의 토큰이어야 함)
 * 2. 승인된 관리자가 본인 한 명뿐이면 409 LAST_ADMIN
 * 3. 내 프로젝트의 완료되지 않은 책은 삭제 표시 + 대기·진행 중 작업 취소. 완료된 책은 도서관 자산이라 남긴다.
 *    남은 책이 없는 프로젝트는 삭제 표시 (잠금 순서 projects → books → jobs)
 * 4. 리프레시 토큰 폐기, 소셜 연결·인증 코드 기록 삭제, 메일 기록의 주소 익명화, 로그인 수단(아이디·비밀번호) 삭제
 * 5. 계정 익명화 (이름·이메일·소속, withdrawn_at). 행은 남긴다 (작업·검수 기록이 가리킴)
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class WithdrawalService {

    private final UserRepository userRepository;
    private final LocalCredentialRepository credentialRepository;
    private final SocialAccountRepository socialAccountRepository;
    private final EmailCodeRepository emailCodeRepository;
    private final NotificationLogRepository notificationLogRepository;
    private final ProjectRepository projectRepository;
    private final BookRepository bookRepository;
    private final PasswordChecker passwordChecker;
    private final IdTokenVerifier idTokenVerifier;
    private final RefreshTokenService refreshTokenService;
    private final JobService jobService;
    private final Clock clock;

    @Transactional(noRollbackFor = BusinessException.class)
    public void withdraw(AuthUser authUser, String password, String idToken) {
        long userId = authUser.userId();
        // ID 토큰 확인(공개키 조회)은 행을 잠그기 전에 한다. 이 계정의 소셜 계정인지는 잠근 뒤에 본다
        Optional<IdTokenVerifier.Identity> identity = Optional.ofNullable(idToken).map(this::verifyIdToken);
        // 관리자면 승인된 관리자 행을 id 순으로 모두 잠근다 (본인 포함). 동시에 탈퇴해도 마지막 한 명은 남게
        List<User> admins = authUser.isApproved() && authUser.role() == UserRole.ADMIN ? userRepository.lockApprovedAdmins() : List.of();
        User user = userRepository.findForUpdateById(userId).orElseThrow(() -> new BusinessException(ErrorCode.UNAUTHORIZED));
        if (user.isWithdrawn()) {
            throw new BusinessException(ErrorCode.UNAUTHORIZED);
        }

        LocalDateTime now = UtcTime.now(clock);
        Optional<LocalCredential> credential = credentialRepository.findForUpdate(userId);
        if (credential.isPresent()) {
            if (password == null) {
                throw BusinessException.withField(ErrorCode.INVALID_INPUT, "password", "필수 항목입니다");
            }
            switch (passwordChecker.check(credential.get(), password, now)) {
                case LOCKED -> throw new BusinessException(ErrorCode.ACCOUNT_LOCKED);
                case MISMATCHED -> throw BusinessException.withField(ErrorCode.CURRENT_PASSWORD_MISMATCH, "password", "불일치");
                case MATCHED -> {
                }
            }
        } else {
            IdTokenVerifier.Identity verified = identity
                    .orElseThrow(() -> BusinessException.withField(ErrorCode.INVALID_INPUT, "idToken", "필수 항목입니다"));
            if (!socialAccountRepository.existsByUserIdAndProviderAndProviderSubject(userId, verified.provider(), verified.subject())) {
                throw BusinessException.withField(ErrorCode.INVALID_INPUT, "idToken", "본인 확인 실패");
            }
        }
        if (!admins.isEmpty() && admins.stream().allMatch(admin -> admin.getId() == userId)) {
            throw new BusinessException(ErrorCode.LAST_ADMIN);
        }

        int[] books = removeUnfinishedBooks(userId, now);
        String originalEmail = user.getEmail();

        // 아래 일괄 UPDATE·DELETE는 실행 전에 지금까지의 변경을 반영하고 영속성 컨텍스트를 비운다. 그래서 엔티티는 마지막에 다시 읽는다
        int revoked = refreshTokenService.revokeAll(userId);
        socialAccountRepository.deleteByUserId(userId);
        emailCodeRepository.deleteByEmail(originalEmail);
        notificationLogRepository.anonymizeForWithdrawal(userId, User.withdrawnEmail(userId));
        credentialRepository.deleteById(userId);
        userRepository.findById(userId).orElseThrow().withdraw(now);
        log.info("회원 탈퇴 userId={} 삭제한 책={} 남긴 완료 책={} 폐기한 토큰={}", userId, books[0], books[1], revoked);
    }

    /** 틀린 토큰은 401이 아니라 400 (앱·웹이 로그인 만료로 오해하지 않게. 비밀번호 불일치도 400) */
    private IdTokenVerifier.Identity verifyIdToken(String idToken) {
        try {
            return idTokenVerifier.verifyAny(idToken);
        } catch (BusinessException e) {
            throw BusinessException.withField(ErrorCode.INVALID_INPUT, "idToken", "본인 확인 실패");
        }
    }

    /** @return [삭제한 책 수, 남긴 완료 책 수] */
    private int[] removeUnfinishedBooks(long ownerId, LocalDateTime now) {
        int removed = 0;
        int kept = 0;
        for (long projectId : projectRepository.findActiveIdsByOwnerId(ownerId)) {
            Project project = projectRepository.findActiveForUpdate(projectId).orElse(null);
            if (project == null) {
                continue;
            }
            List<Long> unfinished = new ArrayList<>();
            boolean hasCompleted = false;
            for (Book book : bookRepository.findActiveByProjectIdForUpdate(projectId)) {
                if (book.hasBeenApproved()) {   // 완료했다가 다시 열어 고치는 중인 책도 남긴다
                    hasCompleted = true;
                    kept++;
                } else {
                    book.markDeleted(now);
                    unfinished.add(book.getId());
                }
            }
            jobService.cancelActiveJobsOfBooks(unfinished, now);
            removed += unfinished.size();
            if (!hasCompleted) {
                project.markDeleted(now);
            }
        }
        return new int[] {removed, kept};
    }
}
