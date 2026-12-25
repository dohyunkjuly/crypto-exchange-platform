package com.exchange.fee.usertier;

import com.exchange.fee.FeeProduct;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface UserFeeTierRepository extends JpaRepository<UserFeeTier, Long> {

    Optional<UserFeeTier> findByUserIdAndProduct(Long userId, FeeProduct product);

    List<UserFeeTier> findByUserId(Long userId);

    List<UserFeeTier> findByUserIdInAndProduct(Collection<Long> userIds, FeeProduct product);

    List<UserFeeTier> findByProduct(FeeProduct product);
}
