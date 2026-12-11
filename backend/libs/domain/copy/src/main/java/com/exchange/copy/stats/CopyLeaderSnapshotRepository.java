package com.exchange.copy.stats;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CopyLeaderSnapshotRepository extends JpaRepository<CopyLeaderSnapshot, CopyLeaderSnapshot.Key> {

    boolean existsByLeaderIdAndDay(UUID leaderId, LocalDate day);

    Optional<CopyLeaderSnapshot> findFirstByLeaderIdAndDayLessThanOrderByDayDesc(UUID leaderId, LocalDate day);

    Optional<CopyLeaderSnapshot> findFirstByLeaderIdOrderByDayDesc(UUID leaderId);

    List<CopyLeaderSnapshot> findByLeaderIdInAndDayGreaterThanEqualOrderByLeaderIdAscDayAsc(Collection<UUID> leaderIds,
                                                                                            LocalDate from);

    List<CopyLeaderSnapshot> findByLeaderIdAndDayBetweenOrderByDayAsc(UUID leaderId, LocalDate from, LocalDate to);
}
