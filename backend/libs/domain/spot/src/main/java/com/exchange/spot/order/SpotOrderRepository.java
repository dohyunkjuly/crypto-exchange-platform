package com.exchange.spot.order;

import java.time.Instant;
import java.util.List;
import java.util.Collection;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Page;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface SpotOrderRepository extends JpaRepository<SpotOrder, UUID> {

    /** Returns 1 if applied, 0 on an overfill or a missing order: the caller must check, nothing is thrown. */
    @Modifying
    @Query("""
            UPDATE SpotOrder o
            SET o.filledQuantity = o.filledQuantity + :fillQuantity,
                o.cumulativeQuoteQuantity = o.cumulativeQuoteQuantity + :fillQuoteQuantity,
                o.status = CASE
                    WHEN o.status IN (com.exchange.spot.order.OrderStatus.CANCELED,
                                      com.exchange.spot.order.OrderStatus.REJECTED,
                                      com.exchange.spot.order.OrderStatus.EXPIRED)
                        THEN o.status
                    WHEN :fillsCompletely = true THEN com.exchange.spot.order.OrderStatus.FILLED
                    WHEN o.status = com.exchange.spot.order.OrderStatus.FILLED THEN o.status
                    ELSE com.exchange.spot.order.OrderStatus.PARTIALLY_FILLED
                END,
                o.version = o.version + 1
            WHERE o.id = :orderId
              AND (o.quoteOrderQty IS NOT NULL OR o.filledQuantity + :fillQuantity <= o.quantity)
              AND (o.quoteOrderQty IS NULL
                   OR o.cumulativeQuoteQuantity + :fillQuoteQuantity <= o.quoteOrderQty)
            """)
    int applyFillAtomically(@Param("orderId") UUID orderId,
                            @Param("fillQuantity") long fillQuantity,
                            @Param("fillQuoteQuantity") long fillQuoteQuantity,
                            @Param("fillsCompletely") boolean fillsCompletely);

    Optional<SpotOrder> findByUserIdAndClientOrderId(Long userId, String clientOrderId);

    /** Claims the one amend in flight; 0 means not claimed. */
    @Modifying
    @Query("""
            UPDATE SpotOrder o
            SET o.amendPending = true, o.version = o.version + 1
            WHERE o.id = :orderId AND o.amendPending = false AND o.status IN :statuses
            """)
    int claimAmend(@Param("orderId") UUID orderId, @Param("statuses") List<OrderStatus> statuses);

    @Query("SELECT o.amendPending FROM SpotOrder o WHERE o.id = :orderId")
    boolean isAmendPending(@Param("orderId") UUID orderId);

    @Query("""
            SELECT o FROM SpotOrder o
             WHERE o.userId = :userId
               AND (:symbolId IS NULL OR o.symbolId = :symbolId)
               AND (:side IS NULL OR o.side = :side)
               AND o.createdAt >= :from AND o.createdAt < :to
             ORDER BY o.createdAt DESC, o.id DESC
            """)
    List<SpotOrder> findHistoryByCreatedAt(@Param("userId") Long userId,
                                           @Param("symbolId") Long symbolId,
                                           @Param("side") Side side,
                                           @Param("from") Instant from,
                                           @Param("to") Instant to,
                                           Pageable pageable);

    @Query("""
            SELECT o FROM SpotOrder o
             WHERE o.userId = :userId
               AND (:symbolId IS NULL OR o.symbolId = :symbolId)
               AND (:side IS NULL OR o.side = :side)
               AND o.updatedAt >= :from AND o.updatedAt < :to
             ORDER BY o.updatedAt DESC, o.id DESC
            """)
    List<SpotOrder> findHistoryByUpdatedAt(@Param("userId") Long userId,
                                           @Param("symbolId") Long symbolId,
                                           @Param("side") Side side,
                                           @Param("from") Instant from,
                                           @Param("to") Instant to,
                                           Pageable pageable);

    List<SpotOrder> findByUserIdAndStatusIn(Long userId, List<OrderStatus> statuses);

    @Query("""
            SELECT o FROM SpotOrder o
             WHERE (:userId IS NULL OR o.userId = :userId)
               AND (:symbolId IS NULL OR o.symbolId = :symbolId)
               AND (:side IS NULL OR o.side = :side)
               AND (:anyStatus = true OR o.status IN :statuses)
               AND (:from IS NULL OR o.createdAt >= :from)
               AND (:to IS NULL OR o.createdAt < :to)
             ORDER BY o.createdAt DESC
            """)
    Page<SpotOrder> search(@Param("userId") Long userId, @Param("symbolId") Long symbolId, @Param("side") Side side,
                           @Param("anyStatus") boolean anyStatus, @Param("statuses") Collection<OrderStatus> statuses,
                           @Param("from") Instant from, @Param("to") Instant to, Pageable pageable);

    long countByUserIdAndStatusIn(Long userId, List<OrderStatus> statuses);

    long countByUserIdAndSymbolIdAndStatusIn(Long userId, Long symbolId, List<OrderStatus> statuses);

    long countByUserIdAndOrderTypeInAndStatusIn(
            Long userId, List<OrderType> orderTypes, List<OrderStatus> statuses);

    long countByUserIdAndSymbolIdAndOrderTypeInAndStatusIn(Long userId, Long symbolId,
            List<OrderType> orderTypes, List<OrderStatus> statuses);
}
