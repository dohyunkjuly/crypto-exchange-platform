package com.exchange.copy.follow;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

public interface CopyFollowRepository extends JpaRepository<CopyFollow, UUID> {

    List<CopyFollow> findByLeaderIdAndStatus(UUID leaderId, FollowStatus status);

    long countByLeaderIdAndStatus(UUID leaderId, FollowStatus status);

    List<CopyFollow> findByUserIdOrderByCreatedAtDesc(Long userId);

    Optional<CopyFollow> findByCopyUserId(Long copyUserId);

    List<CopyFollow> findByStatus(FollowStatus status);

    @Query("SELECT f FROM CopyFollow f WHERE f.status = com.exchange.copy.follow.FollowStatus.ACTIVE "
            + "AND f.leaderId IN (SELECT l.id FROM CopyLeader l WHERE l.status IN ("
            + "com.exchange.copy.leader.LeaderStatus.SUSPENDED, com.exchange.copy.leader.LeaderStatus.CLOSED))")
    List<CopyFollow> findActiveOfLeadersNoLongerLeading();

    /** One statement: the follower may be writing the row too. */
    @Transactional
    @Modifying(clearAutomatically = true)
    @Query("UPDATE CopyFollow f SET f.failuresInRow = f.failuresInRow + 1, f.version = f.version + 1 "
            + "WHERE f.id = :id AND f.status = com.exchange.copy.follow.FollowStatus.ACTIVE")
    int countFailure(@Param("id") UUID id);

    @Transactional
    @Modifying(clearAutomatically = true)
    @Query("UPDATE CopyFollow f SET f.failuresInRow = 0, f.version = f.version + 1 "
            + "WHERE f.id = :id AND f.failuresInRow <> 0")
    int clearFailures(@Param("id") UUID id);

    @Transactional
    @Modifying(clearAutomatically = true)
    @Query("UPDATE CopyFollow f SET f.status = com.exchange.copy.follow.FollowStatus.CLOSING, "
            + "f.closeReason = :reason, f.version = f.version + 1 "
            + "WHERE f.id = :id AND f.status = com.exchange.copy.follow.FollowStatus.ACTIVE")
    int startClosing(@Param("id") UUID id, @Param("reason") CloseReason reason);
}
