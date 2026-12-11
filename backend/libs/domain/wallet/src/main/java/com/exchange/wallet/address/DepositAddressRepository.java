package com.exchange.wallet.address;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface DepositAddressRepository extends JpaRepository<DepositAddress, Long> {

    Optional<DepositAddress> findByUserIdAndAssetNetworkIdAndIsActiveTrue(
            Long userId, Long assetNetworkId);

    List<DepositAddress> findByUserId(Long userId);

    Optional<DepositAddress> findByAssetNetworkIdAndAddressAndMemo(
            Long assetNetworkId, String address, String memo);

    List<DepositAddress> findByAddress(String address);
}
