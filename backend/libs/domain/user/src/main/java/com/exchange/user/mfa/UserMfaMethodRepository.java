package com.exchange.user.mfa;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface UserMfaMethodRepository extends JpaRepository<UserMfaMethod, Long> {

    List<UserMfaMethod> findByUserIdAndVerifiedAtIsNotNullAndRevokedAtIsNull(Long userId);

    List<UserMfaMethod> findByUserId(Long userId);

    boolean existsByUserIdAndVerifiedAtIsNotNullAndRevokedAtIsNull(Long userId);

    Optional<UserMfaMethod> findFirstByUserIdAndMethodTypeAndVerifiedAtIsNullAndRevokedAtIsNull(
            Long userId, MfaMethodType methodType);
}
