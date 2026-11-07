package com.dayseye.server.user.repository;

import com.dayseye.server.user.domain.ApprovalStatus;
import com.dayseye.server.user.domain.User;
import com.dayseye.server.user.domain.UserRole;
import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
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

    /** 가입 승인 요청 메일을 받을 사람: 승인된 관리자 전원 */
    List<User> findAllByApprovalStatusAndRole(ApprovalStatus approvalStatus, UserRole role);
}
