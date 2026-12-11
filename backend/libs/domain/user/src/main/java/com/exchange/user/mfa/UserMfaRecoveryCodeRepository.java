package com.exchange.user.mfa;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface UserMfaRecoveryCodeRepository extends JpaRepository<UserMfaRecoveryCode, Long> {

    Optional<UserMfaRecoveryCode> findByCodeHash(byte[] codeHash);

    List<UserMfaRecoveryCode> findByUserIdAndUsedAtIsNull(Long userId);

    void deleteByUserId(Long userId);

    long countByUserIdAndUsedAtIsNull(Long userId);
}
