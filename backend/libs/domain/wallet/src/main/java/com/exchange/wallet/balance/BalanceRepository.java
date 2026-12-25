package com.exchange.wallet.balance;

import jakarta.persistence.LockModeType;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface BalanceRepository extends JpaRepository<Balance, Long> {

    Optional<Balance> findByUserIdAndAssetId(Long userId, Long assetId);

    List<Balance> findByUserId(Long userId);

    List<Balance> findByUserIdIn(Collection<Long> userIds);

    @Query("SELECT b.assetId, COALESCE(SUM(b.available), 0), COALESCE(SUM(b.locked), 0), COUNT(b) "
            + "FROM Balance b WHERE b.userId NOT IN :exceptUserIds GROUP BY b.assetId")
    List<Object[]> totalsByAssetExcluding(@Param("exceptUserIds") Collection<Long> exceptUserIds);

    /** SELECT ... FOR UPDATE for the write path: @Version catches a lost update afterwards, this prevents one. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT b FROM Balance b WHERE b.userId = :userId AND b.assetId = :assetId")
    Optional<Balance> findForUpdate(@Param("userId") Long userId, @Param("assetId") Long assetId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT b FROM Balance b WHERE b.assetId = :assetId AND b.userId IN :userIds ORDER BY b.id")
    List<Balance> findAllForUpdate(@Param("assetId") Long assetId, @Param("userIds") Collection<Long> userIds);
}
