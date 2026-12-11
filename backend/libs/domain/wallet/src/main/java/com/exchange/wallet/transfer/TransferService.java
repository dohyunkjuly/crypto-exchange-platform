package com.exchange.wallet.transfer;

import com.exchange.wallet.balance.BalanceService;
import com.exchange.wallet.ledger.ReferenceType;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class TransferService {

    private final WalletTransferRepository transfers;
    private final BalanceService balances;

    public TransferService(WalletTransferRepository transfers, BalanceService balances) {
        this.transfers = transfers;
        this.balances = balances;
    }

    /** The caller chooses {@code id}, so a retry is the same transfer. */
    @Transactional
    public WalletTransfer transfer(UUID id, Long fromUserId, Long toUserId, Long assetId, long amount,
                                   Long requestedBy) {
        if (amount <= 0) {
            throw new IllegalArgumentException("a transfer moves a positive amount");
        }
        if (fromUserId.equals(toUserId)) {
            throw new IllegalArgumentException("a transfer has two different sides");
        }
        WalletTransfer existing = transfers.findById(id).orElse(null);
        if (existing != null) {
            return existing;
        }
        String reference = id.toString();
        balances.transferOut(fromUserId, assetId, amount, ReferenceType.TRANSFER, reference, "transfer:" + id + ":out");
        balances.transferIn(toUserId, assetId, amount, ReferenceType.TRANSFER, reference, "transfer:" + id + ":in");
        return transfers.save(new WalletTransfer(id, fromUserId, toUserId, assetId, amount, requestedBy));
    }

    public List<WalletTransfer> history(Long master, List<Long> family, int limit) {
        return transfers.history(master, family, PageRequest.of(0, limit));
    }
}
