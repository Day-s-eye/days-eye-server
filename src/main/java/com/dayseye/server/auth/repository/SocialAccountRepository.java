package com.dayseye.server.auth.repository;

import com.dayseye.server.auth.domain.SocialAccount;
import com.dayseye.server.auth.domain.SocialProvider;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface SocialAccountRepository extends JpaRepository<SocialAccount, Long> {

    Optional<SocialAccount> findByProviderAndProviderSubject(SocialProvider provider, String providerSubject);

    boolean existsByUserIdAndProviderAndProviderSubject(long userId, SocialProvider provider, String providerSubject);

    @Query("select s.provider from SocialAccount s where s.userId = :userId")
    List<SocialProvider> findProvidersByUserId(@Param("userId") long userId);

    @Query("select new com.dayseye.server.auth.repository.UserProvider(s.userId, s.provider) from SocialAccount s where s.userId in :userIds")
    List<UserProvider> findProviders(@Param("userIds") Collection<Long> userIds);

    /** 회원 탈퇴: 소셜 연결을 지운다 (같은 소셜 계정으로 다시 가입할 수 있게) */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("delete from SocialAccount s where s.userId = :userId")
    int deleteByUserId(@Param("userId") long userId);
}
