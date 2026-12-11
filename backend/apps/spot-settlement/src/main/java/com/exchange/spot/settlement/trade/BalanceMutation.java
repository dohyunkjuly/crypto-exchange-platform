package com.exchange.spot.settlement.trade;

import com.exchange.wallet.ledger.ReferenceType;

public record BalanceMutation(Kind kind, Long userId, Long assetId, long amount,
                              ReferenceType referenceType, String referenceId,
                              String idempotencyKey) {

    public enum Kind {
        SETTLE_LOCKED, CREDIT, DEBIT, REBATE, UNLOCK
    }
}
