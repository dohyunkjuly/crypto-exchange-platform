package com.exchange.copy.order;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface CopyOrderRepository extends JpaRepository<CopyOrder, UUID> {

    Optional<CopyOrder> findByOrderId(UUID orderId);

    @Query("SELECT o.followId FROM CopyOrder o WHERE o.leadOrderId = :leadOrderId")
    Set<UUID> followsCopied(@Param("leadOrderId") UUID leadOrderId);

    List<CopyOrder> findByFollowIdOrderByCreatedAtDesc(UUID followId, Pageable page);

    List<CopyOrder> findByOrderIdIn(Collection<UUID> orderIds);

    @Query("SELECT DISTINCT o.symbolId FROM CopyOrder o WHERE o.followId = :followId AND o.orderId IS NOT NULL")
    List<Long> marketsOf(@Param("followId") UUID followId);

    @Query("SELECT o.status, COUNT(o) FROM CopyOrder o WHERE o.leadOrderId IS NOT NULL AND o.createdAt >= :since "
            + "AND o.followId IN (SELECT f.id FROM CopyFollow f WHERE f.leaderId = :leaderId) GROUP BY o.status")
    List<Object[]> outcomesOfLeader(@Param("leaderId") UUID leaderId, @Param("since") Instant since);
}
