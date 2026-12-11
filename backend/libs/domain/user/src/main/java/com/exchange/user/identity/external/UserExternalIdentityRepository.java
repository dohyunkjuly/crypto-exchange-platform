package com.exchange.user.identity.external;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface UserExternalIdentityRepository extends JpaRepository<UserExternalIdentity, Long> {

    Optional<UserExternalIdentity> findByProviderAndSubject(ExternalProvider provider,
                                                           String subject);

    Optional<UserExternalIdentity> findByUserIdAndProvider(Long userId,
                                                          ExternalProvider provider);

    List<UserExternalIdentity> findByUserId(Long userId);
}
