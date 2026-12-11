package com.exchange.wallet.ledger;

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

public interface LedgerEntryRepository extends JpaRepository<LedgerEntry, UUID> {

    @Query("""
            SELECT e FROM LedgerEntry e
             WHERE e.userId = :userId
               AND (:assetId IS NULL OR e.assetId = :assetId)
               AND (:type IS NULL OR e.entryType = :type)
               AND (:from IS NULL OR e.createdAt >= :from)
               AND (:to IS NULL OR e.createdAt < :to)
             ORDER BY e.createdAt DESC, e.id DESC
            """)
    Slice<LedgerEntry> statement(@Param("userId") Long userId, @Param("assetId") Long assetId,
                                 @Param("type") LedgerEntryType type, @Param("from") Instant from,
                                 @Param("to") Instant to, Pageable pageable);

    @Query("""
            SELECT e FROM LedgerEntry e
             WHERE (:assetId IS NULL OR e.assetId = :assetId)
               AND (:type IS NULL OR e.entryType = :type)
               AND (:lo IS NULL OR e.id >= :lo)
               AND (:hi IS NULL OR e.id < :hi)
             ORDER BY e.id DESC
            """)
    Slice<LedgerEntry> latest(@Param("assetId") Long assetId, @Param("type") LedgerEntryType type,
                              @Param("lo") UUID lo, @Param("hi") UUID hi, Pageable pageable);

    boolean existsByIdempotencyKey(String idempotencyKey);

    Optional<LedgerEntry> findByIdempotencyKey(String idempotencyKey);

    @Query("SELECT e.idempotencyKey FROM LedgerEntry e WHERE e.idempotencyKey IN :idempotencyKeys")
    List<String> findExistingIdempotencyKeys(
            @Param("idempotencyKeys") Collection<String> idempotencyKeys);

    /** Half-open {@code [from, to)}: an hour counted twice over-credits. */
    @Query("SELECT e.assetId, e.entryType, SUM(e.amount) FROM LedgerEntry e "
            + "WHERE e.entryType IN :types AND e.createdAt >= :from AND e.createdAt < :to "
            + "GROUP BY e.assetId, e.entryType")
    List<Object[]> sumByAssetAndTypeBetween(@Param("types") Collection<LedgerEntryType> types,
                                            @Param("from") Instant from, @Param("to") Instant to);

    @Query("SELECT COALESCE(SUM(e.amount), 0) FROM LedgerEntry e "
            + "WHERE e.entryType IN :types AND e.assetId = :assetId "
            + "AND e.createdAt >= :from AND e.createdAt < :to")
    long sumByAssetBetween(@Param("types") Collection<LedgerEntryType> types,
                           @Param("assetId") Long assetId,
                           @Param("from") Instant from, @Param("to") Instant to);

    /** {@code DATE()} uses the session timezone, which each app pins to UTC. */
    @Query(value = "SELECT DATE(created_at) AS day, entry_type, SUM(amount) FROM wallet_ledger_entries "
            + "WHERE entry_type IN (:types) AND asset_id = :assetId "
            + "AND created_at >= :from AND created_at < :to "
            + "GROUP BY DATE(created_at), entry_type ORDER BY day", nativeQuery = true)
    List<Object[]> sumByDayAndType(@Param("types") Collection<String> types,
                                   @Param("assetId") Long assetId,
                                   @Param("from") Instant from, @Param("to") Instant to);

    @Query("SELECT COALESCE(SUM(e.amount), 0) FROM LedgerEntry e "
            + "WHERE e.userId = :userId AND e.assetId = :assetId AND e.entryType = :type")
    long sumForAccount(@Param("userId") Long userId, @Param("assetId") Long assetId,
                       @Param("type") LedgerEntryType type);

    @Query("SELECT MAX(e.createdAt) FROM LedgerEntry e "
            + "WHERE e.userId = :userId AND e.entryType = :type")
    Optional<Instant> newestOf(@Param("userId") Long userId, @Param("type") LedgerEntryType type);

    @Query("SELECT MIN(e.createdAt) FROM LedgerEntry e WHERE e.entryType IN :types")
    Optional<Instant> oldestOf(@Param("types") Collection<LedgerEntryType> types);

    @Query("SELECT DISTINCT e.assetId FROM LedgerEntry e WHERE e.entryType IN :types")
    List<Long> assetIdsWithAnyOf(@Param("types") Collection<LedgerEntryType> types);
}
