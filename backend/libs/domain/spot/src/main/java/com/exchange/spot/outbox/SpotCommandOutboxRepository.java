package com.exchange.spot.outbox;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

public interface SpotCommandOutboxRepository extends JpaRepository<SpotCommandOutbox, UUID> {

    @Query("SELECT COUNT(o) > 0 FROM SpotCommandOutbox o "
            + "WHERE o.orderId = :orderId AND o.publishedAt IS NULL")
    boolean hasPendingForOrder(@Param("orderId") UUID orderId);

    @Query("SELECT COUNT(o) > 0 FROM SpotCommandOutbox o "
            + "WHERE o.userId = :userId AND o.publishedAt IS NULL")
    boolean hasPendingForUser(@Param("userId") Long userId);

    @Query("SELECT COUNT(o) > 0 FROM SpotCommandOutbox o "
            + "WHERE o.orderId = :orderId AND o.publishedAt IS NULL AND o.id <> :self")
    boolean hasOtherPendingForOrder(@Param("orderId") UUID orderId, @Param("self") UUID self);

    @Query("SELECT COUNT(o) > 0 FROM SpotCommandOutbox o "
            + "WHERE o.userId = :userId AND o.publishedAt IS NULL AND o.id <> :self")
    boolean hasOtherPendingForUser(@Param("userId") Long userId, @Param("self") UUID self);

    @Query("SELECT o FROM SpotCommandOutbox o "
            + "WHERE o.publishedAt IS NULL AND o.createdAt < :before ORDER BY o.createdAt")
    List<SpotCommandOutbox> findPending(@Param("before") Instant before, Pageable page);

    /** {@code self} is excluded: the column keeps microseconds, so a row with nanoseconds would count as older than itself. */
    @Query("SELECT COUNT(o) > 0 FROM SpotCommandOutbox o WHERE o.orderId = :orderId "
            + "AND o.publishedAt IS NULL AND o.createdAt <= :createdAt AND o.id <> :self")
    boolean hasOlderPendingForOrder(@Param("orderId") UUID orderId, @Param("createdAt") Instant createdAt,
                                    @Param("self") UUID self);

    @Query("SELECT COUNT(o) > 0 FROM SpotCommandOutbox o WHERE o.userId = :userId "
            + "AND o.publishedAt IS NULL AND o.createdAt <= :createdAt AND o.id <> :self")
    boolean hasOlderPendingForUser(@Param("userId") Long userId, @Param("createdAt") Instant createdAt,
                                   @Param("self") UUID self);

    @Modifying
    @Transactional
    @Query("UPDATE SpotCommandOutbox o SET o.publishedAt = :at "
            + "WHERE o.id = :id AND o.publishedAt IS NULL")
    int markPublished(@Param("id") UUID id, @Param("at") Instant at);

    @Modifying
    @Transactional
    @Query("UPDATE SpotCommandOutbox o SET o.publishedAt = :at "
            + "WHERE o.id IN :ids AND o.publishedAt IS NULL")
    int markPublishedAll(@Param("ids") Collection<UUID> ids, @Param("at") Instant at);

    @Modifying
    @Transactional
    @Query("DELETE FROM SpotCommandOutbox o WHERE o.publishedAt < :before")
    int deletePublishedBefore(@Param("before") Instant before);
}
