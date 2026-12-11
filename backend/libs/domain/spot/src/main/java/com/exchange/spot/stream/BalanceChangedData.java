package com.exchange.spot.stream;

import com.exchange.common.money.Money;
import com.exchange.contracts.spot.v1.BalanceChanged;

/** Arrival order is not write order: apply a frame only if its version is newer than the one held for that asset (docs/reference/sockets.md). */
public record BalanceChangedData(String asset,
                                 String free,
                                 String locked,
                                 long version) {

    public static BalanceChangedData of(BalanceChanged change, String assetSymbol) {
        return new BalanceChangedData(assetSymbol,
                Money.toDecimal(change.getFree()),
                Money.toDecimal(change.getLocked()),
                change.getVersion());
    }
}
