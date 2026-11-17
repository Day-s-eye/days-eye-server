package com.dayseye.server.auth.repository;

import com.dayseye.server.auth.domain.RefreshToken;
import java.time.LocalDateTime;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface RefreshTokenRepository extends JpaRepository<RefreshToken, Long> {

    Optional<RefreshToken> findByTokenHash(String tokenHash);

    /**
     * 아직 폐기되지 않았을 때만 폐기한다. 바뀐 행 수가 1이면 이 요청이 폐기에 성공한 것.
     * 같은 토큰으로 동시에 재발급해도 한 요청만 1을 받는다 (MySQL은 UPDATE 때 최신 값을 다시 확인).
     */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("update RefreshToken t set t.revokedAt = :now where t.id = :id and t.revokedAt is null")
    int revokeIfActive(@Param("id") Long id, @Param("now") LocalDateTime now);

    /** 비밀번호 변경·재설정, 가입 반려 때 그 사용자의 리프레시 토큰을 전부 폐기 */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("update RefreshToken t set t.revokedAt = :now where t.userId = :userId and t.revokedAt is null")
    int revokeAllActive(@Param("userId") Long userId, @Param("now") LocalDateTime now);
}
