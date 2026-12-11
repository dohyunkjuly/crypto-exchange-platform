package com.exchange.spot.trade;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface SpotTradeRepository extends JpaRepository<SpotTrade, UUID> {

    @Query("SELECT COALESCE(SUM(t.quoteQuantity), 0), COUNT(t) FROM SpotTrade t "
            + "WHERE t.symbolId = :symbolId AND t.executedAt >= :from AND t.executedAt < :to")
    List<Object[]> volumeBetween(@Param("symbolId") Long symbolId, @Param("from") Instant from, @Param("to") Instant to);

    @Query("SELECT t.buyerUserId, COALESCE(SUM(t.quoteQuantity), 0), COUNT(t) FROM SpotTrade t "
            + "WHERE t.symbolId = :symbolId AND t.executedAt >= :from AND t.executedAt < :to "
            + "GROUP BY t.buyerUserId")
    List<Object[]> buyerVolumeBetween(@Param("symbolId") Long symbolId, @Param("from") Instant from,
                                      @Param("to") Instant to);

    @Query("SELECT t.sellerUserId, COALESCE(SUM(t.quoteQuantity), 0), COUNT(t) FROM SpotTrade t "
            + "WHERE t.symbolId = :symbolId AND t.executedAt >= :from AND t.executedAt < :to "
            + "GROUP BY t.sellerUserId")
    List<Object[]> sellerVolumeBetween(@Param("symbolId") Long symbolId, @Param("from") Instant from,
                                       @Param("to") Instant to);

    @Query("SELECT t FROM SpotTrade t WHERE t.symbolId = :symbolId AND t.sequence > :after "
            + "AND (t.buyerUserId = :userId OR t.sellerUserId = :userId) ORDER BY t.sequence")
    List<SpotTrade> ofAccountAfter(@Param("userId") Long userId, @Param("symbolId") Long symbolId,
                                   @Param("after") long after);

    @Query("SELECT t FROM SpotTrade t WHERE t.symbolId = :symbolId AND t.executedAt < :before "
            + "ORDER BY t.executedAt DESC, t.sequence DESC LIMIT 1")
    Optional<SpotTrade> lastBefore(@Param("symbolId") Long symbolId, @Param("before") Instant before);

    List<SpotTrade> findByBuyerOrderIdOrSellerOrderId(UUID buyerOrderId, UUID sellerOrderId);

    @Query("SELECT t.sequence FROM SpotTrade t WHERE t.symbolId = :symbolId "
            + "AND t.sequence IN :sequences")
    List<Long> findExistingSequences(@Param("symbolId") Long symbolId,
                                     @Param("sequences") Collection<Long> sequences);

    @Query("""
            SELECT t FROM SpotTrade t
             WHERE ((:buys = true AND t.buyerUserId = :userId)
                 OR (:sells = true AND t.sellerUserId = :userId))
               AND (:symbolId IS NULL OR t.symbolId = :symbolId)
               AND t.executedAt >= :from AND t.executedAt < :to
             ORDER BY t.executedAt DESC, t.id DESC
            """)
    List<SpotTrade> findUserTrades(@Param("userId") Long userId,
                                   @Param("symbolId") Long symbolId,
                                   @Param("buys") boolean buys,
                                   @Param("sells") boolean sells,
                                   @Param("from") Instant from,
                                   @Param("to") Instant to,
                                   Pageable pageable);

    @Query("""
            SELECT t FROM SpotTrade t
             WHERE t.buyerUserId = :userId
               AND (:symbolId IS NULL OR t.symbolId = :symbolId)
               AND (:from IS NULL OR t.executedAt >= :from)
               AND (:to IS NULL OR t.executedAt < :to)
             ORDER BY t.executedAt DESC, t.id DESC
            """)
    List<SpotTrade> boughtBy(@Param("userId") Long userId, @Param("symbolId") Long symbolId,
                             @Param("from") Instant from, @Param("to") Instant to, Pageable pageable);

    @Query("""
            SELECT t FROM SpotTrade t
             WHERE t.sellerUserId = :userId
               AND (:symbolId IS NULL OR t.symbolId = :symbolId)
               AND (:from IS NULL OR t.executedAt >= :from)
               AND (:to IS NULL OR t.executedAt < :to)
             ORDER BY t.executedAt DESC, t.id DESC
            """)
    List<SpotTrade> soldBy(@Param("userId") Long userId, @Param("symbolId") Long symbolId,
                           @Param("from") Instant from, @Param("to") Instant to, Pageable pageable);

    @Query("""
            SELECT t FROM SpotTrade t
             WHERE (:symbolId IS NULL OR t.symbolId = :symbolId)
               AND (:lo IS NULL OR t.id >= :lo)
               AND (:hi IS NULL OR t.id < :hi)
             ORDER BY t.id DESC
            """)
    Slice<SpotTrade> latest(@Param("symbolId") Long symbolId, @Param("lo") UUID lo, @Param("hi") UUID hi,
                            Pageable pageable);
}
