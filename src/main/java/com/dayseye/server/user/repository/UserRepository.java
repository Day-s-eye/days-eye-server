package com.dayseye.server.user.repository;

import com.dayseye.server.user.domain.ApprovalStatus;
import com.dayseye.server.user.domain.User;
import com.dayseye.server.user.domain.UserRole;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface UserRepository extends JpaRepository<User, Long> {

    /** 이메일은 소문자로 저장하므로 소문자로 바꾼 값으로 찾는다 */
    Optional<User> findByEmail(String email);

    boolean existsByEmail(String email);

    /** 가입 승인 요청 메일을 받을 사람: 승인된 관리자 전원 */
    List<User> findAllByApprovalStatusAndRole(ApprovalStatus approvalStatus, UserRole role);
}
