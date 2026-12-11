package com.exchange.spot.settlement.trade;

import com.exchange.wallet.balance.BalanceService;
import com.exchange.wallet.balance.BalanceService.MovementKind;
import com.exchange.wallet.balance.BalanceService.PendingMovement;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class BalanceEffectService {

    private final BalanceService balanceService;

    public BalanceEffectService(BalanceService balanceService) {
        this.balanceService = balanceService;
    }

    @Transactional
    public void applyGroup(List<BalanceMutation> mutations) {
        if (mutations.isEmpty()) {
            return;
        }
        BalanceMutation first = mutations.get(0);
        List<PendingMovement> movements = mutations.stream()
                .map(BalanceEffectService::toPendingMovement)
                .toList();
        balanceService.applyBatch(first.userId(), first.assetId(), movements);
    }

    private static PendingMovement toPendingMovement(BalanceMutation m) {
        MovementKind kind = switch (m.kind()) {
            case SETTLE_LOCKED -> MovementKind.SETTLE_LOCKED;
            case CREDIT -> MovementKind.CREDIT;
            case DEBIT -> MovementKind.DEBIT;
            case REBATE -> MovementKind.REBATE;
            case UNLOCK -> MovementKind.UNLOCK;
        };
        return new PendingMovement(kind, m.amount(), m.referenceType(), m.referenceId(),
                m.idempotencyKey());
    }
}
