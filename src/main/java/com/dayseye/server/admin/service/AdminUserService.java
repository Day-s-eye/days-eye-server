package com.dayseye.server.admin.service;

import com.dayseye.server.admin.dto.AdminUser;
import com.dayseye.server.admin.dto.AdminUserPage;
import com.dayseye.server.admin.dto.ApproveUserRequest;
import com.dayseye.server.auth.domain.SocialProvider;
import com.dayseye.server.auth.repository.LocalCredentialRepository;
import com.dayseye.server.auth.repository.SocialAccountRepository;
import com.dayseye.server.auth.repository.UserLoginId;
import com.dayseye.server.auth.repository.UserProvider;
import com.dayseye.server.auth.service.RefreshTokenService;
import com.dayseye.server.book.repository.BookRepository;
import com.dayseye.server.common.error.BusinessException;
import com.dayseye.server.common.error.ErrorCode;
import com.dayseye.server.common.util.LikePattern;
import com.dayseye.server.common.util.UtcTime;
import com.dayseye.server.notification.domain.NotificationType;
import com.dayseye.server.notification.service.NotificationService;
import com.dayseye.server.user.domain.ApprovalStatus;
import com.dayseye.server.user.domain.User;
import com.dayseye.server.user.domain.UserRole;
import com.dayseye.server.user.dto.UserRef;
import com.dayseye.server.user.repository.UserRepository;
import java.time.Clock;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 가입 승인 (6단계 관리자 API 중 3개를 4단계로 앞당김): 사용자 목록, 승인, 반려. 역할 변경은 2026-12-01, 승인 해제는 2026-12-02 추가.
 * 승인·반려는 "아직 승인 대기일 때만" 바꾸는 조건부 UPDATE라, 관리자 여럿이 동시에 눌러도 하나만 반영되고 결과 메일도 한 번만 나간다.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AdminUserService {

    private final UserRepository userRepository;
    private final LocalCredentialRepository credentialRepository;
    private final SocialAccountRepository socialAccountRepository;
    private final RefreshTokenService refreshTokenService;
    private final BookRepository bookRepository;
    private final NotificationService notificationService;
    private final Clock clock;

    /** 기본은 승인 대기만, 가입 순(오래된 것부터) */
    @Transactional(readOnly = true)
    public AdminUserPage list(ApprovalStatus status, UserRole role, String q, int page, int size) {
        Sort sort = Sort.by(Sort.Direction.ASC, "createdAt").and(Sort.by(Sort.Direction.ASC, "id"));
        Page<User> result = userRepository.searchForAdmin(status, role, LikePattern.contains(q), PageRequest.of(page, size, sort));
        return new AdminUserPage(toAdminUsers(result.getContent()), page, size, result.getTotalElements());
    }

    /** 승인: 역할·소속 지정, 처리자·시각 기록, 결과 메일 (커밋 뒤 발송) */
    @Transactional
    public AdminUser approve(long adminId, long userId, ApproveUserRequest request) {
        int updated = userRepository.approveIfPending(userId, request.role(), request.org(), adminId, UtcTime.now(clock),
                ApprovalStatus.APPROVED, ApprovalStatus.PENDING);
        User user = processed(userId, updated);
        notificationService.send(NotificationType.APPROVAL_RESULT, user.getId(), null, AdminMails.approved(user));
        return toAdminUsers(List.of(user)).getFirst();
    }

    /** 반려: 사유·처리자·시각 기록, 그 사용자의 리프레시 토큰 전부 폐기, 결과 메일 */
    @Transactional
    public AdminUser reject(long adminId, long userId, String reason) {
        int updated = userRepository.rejectIfPending(userId, reason, adminId, UtcTime.now(clock),
                ApprovalStatus.REJECTED, ApprovalStatus.PENDING);
        User user = processed(userId, updated);
        refreshTokenService.revokeAll(userId);
        notificationService.send(NotificationType.APPROVAL_RESULT, user.getId(), null, AdminMails.rejected(user));
        return toAdminUsers(List.of(user)).getFirst();
    }

    /**
     * 역할 변경: 승인된 사용자만. 같은 역할이면 그대로 200.
     * 승인된 관리자 행을 먼저 id 순으로 모두 잠근 뒤 대상 행을 잠근다 (회원 탈퇴와 같은 순서). 동시에 여러 명을 내려도 한 명은 남는다.
     * - 관리자 → 제작 담당자: 남는 승인된 관리자가 없으면 409 LAST_ADMIN (본인을 내리는 것도 같음)
     * - 제작 담당자 → 관리자: 그 사람의 프로젝트에 완료되지 않은 책이 있으면 409 INVALID_STATE (주인만 하는 작업이 멈추므로)
     */
    @Transactional
    public AdminUser changeRole(long userId, UserRole role) {
        List<User> admins = userRepository.lockApprovedAdmins();
        User user = userRepository.findForUpdateById(userId).filter(u -> !u.isWithdrawn())
                .orElseThrow(() -> new BusinessException(ErrorCode.USER_NOT_FOUND));
        if (user.getApprovalStatus() != ApprovalStatus.APPROVED) {
            throw BusinessException.withField(ErrorCode.INVALID_STATE, "userId", "승인된 사용자만 역할을 바꿀 수 있습니다");
        }
        if (user.getRole() != role) {
            if (role == UserRole.PRODUCER && admins.stream().allMatch(admin -> admin.getId() == userId)) {
                throw new BusinessException(ErrorCode.LAST_ADMIN);
            }
            if (role == UserRole.ADMIN && bookRepository.existsUnfinishedOfOwner(userId)) {
                throw BusinessException.withField(ErrorCode.INVALID_STATE, "role", "완료되지 않은 책이 있는 사용자는 관리자로 바꿀 수 없습니다");
            }
            user.changeRole(role);
        }
        return toAdminUsers(List.of(user)).getFirst();
    }

    /**
     * 승인 해제: 승인된 제작 담당자만 승인 대기로 되돌린다 (관리자는 먼저 역할 변경으로 내린다).
     * 대상 행을 잠그고 확인하므로 동시에 눌러도 하나만 반영되고 나머지는 409 INVALID_STATE.
     * 리프레시 토큰을 전부 폐기하고, 남은 액세스 토큰은 승인 게이트가 다음 요청부터 403 NOT_APPROVED로 막는다. 책·작업은 그대로, 메일 없음
     */
    @Transactional
    public AdminUser revoke(long adminId, long userId) {
        User user = userRepository.findForUpdateById(userId).filter(u -> !u.isWithdrawn())
                .orElseThrow(() -> new BusinessException(ErrorCode.USER_NOT_FOUND));
        if (user.getApprovalStatus() != ApprovalStatus.APPROVED) {
            throw BusinessException.withField(ErrorCode.INVALID_STATE, "userId", "승인된 사용자만 승인 해제할 수 있습니다");
        }
        if (user.getRole() != UserRole.PRODUCER) {
            throw BusinessException.withField(ErrorCode.INVALID_STATE, "userId", "관리자는 승인 해제할 수 없습니다. 먼저 제작 담당자로 바꿔 주세요");
        }
        user.revokeApproval(adminId, UtcTime.now(clock));
        refreshTokenService.revokeAll(userId);
        log.info("승인 해제 userId={} 처리자 adminId={}", userId, adminId);
        return toAdminUsers(List.of(user)).getFirst();
    }

    /** 바뀐 행이 없으면: 없거나 탈퇴한 사용자 404, 이미 처리된 사용자 409 */
    private User processed(long userId, int updated) {
        if (updated != 1) {
            throw userRepository.findById(userId).filter(u -> !u.isWithdrawn()).isPresent()
                    ? new BusinessException(ErrorCode.ALREADY_PROCESSED)
                    : new BusinessException(ErrorCode.USER_NOT_FOUND);
        }
        return userRepository.findById(userId).orElseThrow(() -> new BusinessException(ErrorCode.USER_NOT_FOUND));
    }

    /** 아이디·소셜 계정·처리자 이름을 사용자 수와 관계없이 쿼리 몇 번으로 모아 읽는다 */
    private List<AdminUser> toAdminUsers(List<User> users) {
        if (users.isEmpty()) {
            return List.of();
        }
        Set<Long> ids = users.stream().map(User::getId).collect(Collectors.toSet());
        Map<Long, String> loginIds = credentialRepository.findLoginIds(ids).stream()
                .collect(Collectors.toMap(UserLoginId::userId, UserLoginId::loginId));
        Map<Long, List<SocialProvider>> providers = socialAccountRepository.findProviders(ids).stream()
                .collect(Collectors.groupingBy(UserProvider::userId,
                        Collectors.mapping(UserProvider::provider, Collectors.toList())));
        Set<Long> processorIds = new HashSet<>();
        users.stream().map(User::getProcessedBy).filter(Objects::nonNull).forEach(processorIds::add);
        Map<Long, UserRef> processors = userRepository.findAllById(processorIds).stream()
                .collect(Collectors.toMap(User::getId, u -> new UserRef(u.getId(), u.getName())));

        return users.stream().map(u -> new AdminUser(
                u.getId(), u.getName(), u.getEmail(), u.getOrg(), u.getApprovalStatus(), u.getRole(),
                loginIds.get(u.getId()),
                providers.getOrDefault(u.getId(), List.of()).stream().sorted().toList(),
                u.getProcessedBy() == null ? null : processors.get(u.getProcessedBy()),
                UtcTime.toSeoul(u.getProcessedAt()), u.getRejectReason(), UtcTime.toSeoul(u.getCreatedAt())))
                .toList();
    }
}
