package com.exchange.user.email;

import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface UserEmailVerificationTokenRepository
        extends JpaRepository<UserEmailVerificationToken, Long> {

    /** By user, never by code alone: six digits collide, and one account's code would open another's. */
    Optional<UserEmailVerificationToken> findByUserIdAndUsedAtIsNull(Long userId);

    void deleteByUserIdAndUsedAtIsNull(Long userId);
}
