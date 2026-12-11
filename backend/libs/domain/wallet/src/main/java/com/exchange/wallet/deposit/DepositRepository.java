package com.exchange.wallet.deposit;

import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface DepositRepository extends JpaRepository<Deposit, Long> {

    Optional<Deposit> findByAssetNetworkIdAndTxHashAndTxOutputIndex(
            Long assetNetworkId, String txHash, int txOutputIndex);

    Page<Deposit> findByUserIdOrderByCreatedAtDesc(Long userId, Pageable pageable);

    List<Deposit> findByStatusIn(List<DepositStatus> statuses);

    List<Deposit> findByTxHash(String txHash);
}
