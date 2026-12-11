package com.exchange.wallet.withdrawal;

import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface WithdrawalRepository extends JpaRepository<Withdrawal, Long> {

    Optional<Withdrawal> findByIdempotencyKey(String idempotencyKey);

    Page<Withdrawal> findByUserIdOrderByCreatedAtDesc(Long userId, Pageable pageable);

    Page<Withdrawal> findByStatusOrderByRequestedAtAsc(WithdrawalStatus status, Pageable pageable);

    List<Withdrawal> findByStatusIn(List<WithdrawalStatus> statuses);

    Optional<Withdrawal> findByTxHash(String txHash);
}
