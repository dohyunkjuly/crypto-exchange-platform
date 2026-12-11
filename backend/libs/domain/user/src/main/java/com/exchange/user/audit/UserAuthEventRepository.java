package com.exchange.user.audit;

import java.time.Instant;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface UserAuthEventRepository extends JpaRepository<UserAuthEvent, Long> {

    Page<UserAuthEvent> findByUserIdOrderByCreatedAtDesc(Long userId, Pageable pageable);

    long countByIpAddressAndEventTypeAndOutcomeAndCreatedAtAfter(
            String ipAddress, AuthEventType eventType, AuthOutcome outcome, Instant after);

    long countByEmailAttemptedAndEventTypeAndOutcomeAndCreatedAtAfter(
            String emailAttempted, AuthEventType eventType, AuthOutcome outcome,
            Instant after);

}
