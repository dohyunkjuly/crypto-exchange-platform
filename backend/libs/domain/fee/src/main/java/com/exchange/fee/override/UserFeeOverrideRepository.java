package com.exchange.fee.override;

import com.exchange.fee.FeeProduct;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface UserFeeOverrideRepository extends JpaRepository<UserFeeOverride, Long> {

    Optional<UserFeeOverride> findByUserIdAndProduct(Long userId, FeeProduct product);

    List<UserFeeOverride> findByUserId(Long userId);

    List<UserFeeOverride> findByUserIdInAndProduct(Collection<Long> userIds, FeeProduct product);

    List<UserFeeOverride> findByExpiresAtBefore(Instant before);
}
