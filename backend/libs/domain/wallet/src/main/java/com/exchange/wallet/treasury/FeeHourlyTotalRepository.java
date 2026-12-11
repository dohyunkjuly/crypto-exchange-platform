package com.exchange.wallet.treasury;

import java.time.Instant;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface FeeHourlyTotalRepository extends JpaRepository<FeeHourlyTotal, FeeHourlyTotal.Key> {

    @Query("SELECT MAX(t.periodStart) FROM FeeHourlyTotal t")
    Optional<Instant> newestPeriodStart();

    @Query("SELECT COALESCE(SUM(t.amount), 0) FROM FeeHourlyTotal t "
            + "WHERE t.assetId = :assetId AND t.periodStart < :end")
    long sumBefore(@Param("assetId") Long assetId, @Param("end") Instant end);

    boolean existsByPeriodStart(Instant periodStart);
}
