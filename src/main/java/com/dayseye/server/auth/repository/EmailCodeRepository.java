package com.dayseye.server.auth.repository;

import com.dayseye.server.auth.domain.CodePurpose;
import com.dayseye.server.auth.domain.EmailCode;
import jakarta.persistence.LockModeType;
import java.time.LocalDateTime;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface EmailCodeRepository extends JpaRepository<EmailCode, Long> {

    /** 이 이메일·용도로 가장 최근에 발급한 코드 (이것만 유효). 확인 전에 행을 잠근다 */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<EmailCode> findFirstByEmailAndPurposeOrderByIdDesc(String email, CodePurpose purpose);

    /** 60초 간격 확인 */
    boolean existsByEmailAndPurposeAndCreatedAtAfter(String email, CodePurpose purpose, LocalDateTime since);

    /** 최근 24시간 발급 횟수 (용도 합산) */
    long countByEmailAndCreatedAtAfter(String email, LocalDateTime since);

    /** 회원 탈퇴: 그 이메일의 인증 코드 기록을 지운다 */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("delete from EmailCode c where c.email = :email")
    int deleteByEmail(@Param("email") String email);
}
