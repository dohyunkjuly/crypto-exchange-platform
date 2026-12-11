package com.exchange.copy.leader;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CopyLeaderRepository extends JpaRepository<CopyLeader, UUID> {

    Optional<CopyLeader> findByUserId(Long userId);

    Optional<CopyLeader> findByLeadUserId(Long leadUserId);

    List<CopyLeader> findByStatusOrderByCreatedAtAsc(LeaderStatus status);

    Page<CopyLeader> findByStatus(LeaderStatus status, Pageable page);

    Optional<CopyLeader> findByDisplayName(String displayName);
}
