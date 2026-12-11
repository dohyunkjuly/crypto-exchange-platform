package com.exchange.fee.volume;

import com.exchange.fee.FeeProduct;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface UserDailyVolumeRepository extends JpaRepository<UserDailyVolume, Long> {

    /** Wipes a day for the recount. One statement: flushed deletes would run after the inserts and collide. */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("DELETE FROM UserDailyVolume v WHERE v.tradeDate = :tradeDate AND v.product = :product")
    void deleteByTradeDateAndProduct(@Param("tradeDate") LocalDate tradeDate, @Param("product") FeeProduct product);

    @Query("""
            SELECT COALESCE(SUM(v.volume), 0) FROM UserDailyVolume v
             WHERE v.userId IN :userIds
               AND v.product = :product
               AND v.tradeDate >= :from
               AND v.tradeDate <= :to
            """)
    long sumVolume(@Param("userIds") Collection<Long> userIds,
                   @Param("product") FeeProduct product,
                   @Param("from") LocalDate from,
                   @Param("to") LocalDate to);

    @Query("""
            SELECT DISTINCT v.userId FROM UserDailyVolume v
             WHERE v.product = :product AND v.tradeDate >= :from
            """)
    List<Long> findUserIdsWithVolumeSince(@Param("product") FeeProduct product,
                                          @Param("from") LocalDate from);
}
