package com.exchange.user.kyc;

import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface UserKycProfileRepository extends JpaRepository<UserKycProfile, Long> {

    Optional<UserKycProfile> findByUserId(Long userId);

    Page<UserKycProfile> findByStatusOrderBySubmittedAtAsc(KycStatus status, Pageable pageable);

    Page<UserKycProfile> findByStatusOrderByReviewedAtDesc(KycStatus status, Pageable pageable);
}
