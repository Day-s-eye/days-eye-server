package com.dayseye.server.auth.repository;

import com.dayseye.server.auth.domain.SocialAccount;
import com.dayseye.server.auth.domain.SocialProvider;
import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface SocialAccountRepository extends JpaRepository<SocialAccount, Long> {

    @Query("select s.provider from SocialAccount s where s.userId = :userId")
    List<SocialProvider> findProvidersByUserId(@Param("userId") long userId);

    @Query("select new com.dayseye.server.auth.repository.UserProvider(s.userId, s.provider) from SocialAccount s where s.userId in :userIds")
    List<UserProvider> findProviders(@Param("userIds") Collection<Long> userIds);
}
