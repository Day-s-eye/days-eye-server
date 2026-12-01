package com.dayseye.server.user.repository;

import com.dayseye.server.user.domain.ApprovalStatus;
import com.dayseye.server.user.domain.User;
import com.dayseye.server.user.domain.UserRole;
import jakarta.persistence.LockModeType;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface UserRepository extends JpaRepository<User, Long> {

    /** 이메일은 소문자로 저장하므로 소문자로 바꾼 값으로 찾는다 */
    Optional<User> findByEmail(String email);

    /** 인증 코드 발급 전에 그 사용자 행을 잠근다 (같은 이메일로 동시에 요청해도 코드는 하나만 발급) */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select u from User u where u.email = :email")
    Optional<User> findForUpdateByEmail(@Param("email") String email);

    boolean existsByEmail(String email);

    /** 가입 승인 요청·작업 실패 메일을 받을 사람: 승인된 관리자 전원 (탈퇴한 사람 제외) */
    List<User> findAllByApprovalStatusAndRoleAndWithdrawnAtIsNull(ApprovalStatus approvalStatus, UserRole role);

    /**
     * 마지막 관리자 확인: 승인된 관리자 행을 id 순으로 모두 잠근다 (탈퇴한 사람 제외).
     * 관리자 둘이 동시에 탈퇴해도 한 명은 남도록 (같은 순서로 잠가 서로 기다리기만 한다)
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            select u from User u
            where u.approvalStatus = com.dayseye.server.user.domain.ApprovalStatus.APPROVED
              and u.role = com.dayseye.server.user.domain.UserRole.ADMIN and u.withdrawnAt is null
            order by u.id
            """)
    List<User> lockApprovedAdmins();

    /** 탈퇴 전에 사용자 행을 잠근다 (같은 사람의 동시 요청, 마지막 관리자 확인) */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select u from User u where u.id = :id")
    Optional<User> findForUpdateById(@Param("id") long id);

    /** 관리자 사용자 목록: 승인 상태(와 역할)로 거르고 (탈퇴한 사람 제외), pattern이 있으면 이름·이메일·소속에서 부분 일치 */
    @Query("""
            select u from User u
            where u.approvalStatus = :status and u.withdrawnAt is null
              and (:role is null or u.role = :role)
              and (:pattern is null
                   or u.name like :pattern escape '!'
                   or u.email like :pattern escape '!'
                   or u.org like :pattern escape '!')
            """)
    Page<User> searchForAdmin(@Param("status") ApprovalStatus status, @Param("role") UserRole role, @Param("pattern") String pattern,
                             Pageable pageable);

    /**
     * 승인: 아직 승인 대기일 때만 바꾼다. 바뀐 행 수가 1이면 이 요청이 처리한 것
     * (관리자 여럿이 동시에 승인·반려해도 하나만 반영되고 나머지는 0 → 409 ALREADY_PROCESSED).
     */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("""
            update User u set u.approvalStatus = :approved, u.role = :role, u.org = :org,
                   u.processedBy = :adminId, u.processedAt = :now
            where u.id = :userId and u.approvalStatus = :pending and u.withdrawnAt is null
            """)
    int approveIfPending(@Param("userId") long userId, @Param("role") UserRole role, @Param("org") String org,
                         @Param("adminId") long adminId, @Param("now") LocalDateTime now,
                         @Param("approved") ApprovalStatus approved, @Param("pending") ApprovalStatus pending);

    /** 반려: 승인과 같은 방식 (조건부 UPDATE) */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("""
            update User u set u.approvalStatus = :rejected, u.rejectReason = :reason,
                   u.processedBy = :adminId, u.processedAt = :now
            where u.id = :userId and u.approvalStatus = :pending and u.withdrawnAt is null
            """)
    int rejectIfPending(@Param("userId") long userId, @Param("reason") String reason,
                        @Param("adminId") long adminId, @Param("now") LocalDateTime now,
                        @Param("rejected") ApprovalStatus rejected, @Param("pending") ApprovalStatus pending);
}
