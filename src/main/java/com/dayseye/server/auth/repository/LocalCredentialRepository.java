package com.dayseye.server.auth.repository;

import com.dayseye.server.auth.domain.LocalCredential;
import jakarta.persistence.LockModeType;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface LocalCredentialRepository extends JpaRepository<LocalCredential, Long> {

    /**
     * 아이디로 사용자 id만 찾는다 (잠그지 않음). DB 정렬 규칙이 대소문자를 구분하지 않아 "Hong123"도 "hong123"을 찾는다.
     * 없는 아이디를 FOR UPDATE로 찾으면 빈 구간이 잠겨 같은 아이디 가입이 잠시 막히므로, 먼저 이렇게 찾고 id로 잠근다.
     */
    @Query("select c.userId from LocalCredential c where c.loginId = :loginId")
    Optional<Long> findUserIdByLoginId(@Param("loginId") String loginId);

    /** 실패 횟수를 바꾸기 전에 행을 잠근다 (SELECT … FOR UPDATE) */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select c from LocalCredential c where c.userId = :userId")
    Optional<LocalCredential> findForUpdate(@Param("userId") long userId);

    @Query("select c.loginId from LocalCredential c where c.userId = :userId")
    Optional<String> findLoginIdByUserId(@Param("userId") long userId);

    boolean existsByLoginId(String loginId);

    @Query("select new com.dayseye.server.auth.repository.UserLoginId(c.userId, c.loginId) from LocalCredential c where c.userId in :userIds")
    List<UserLoginId> findLoginIds(@Param("userIds") Collection<Long> userIds);
}
