package com.exchange.spot.openapi.wallet.dto;

import com.exchange.common.money.Money;
import com.exchange.wallet.asset.Asset;
import com.exchange.wallet.balance.Balance;

public record BalanceView(String asset, String available, String locked, String total, long version) {
    public static BalanceView of(Balance balance, Asset asset) {
        return new BalanceView(asset.getSymbol(), Money.toDecimal(balance.getAvailable()),
                Money.toDecimal(balance.getLocked()), Money.toDecimal(balance.getTotal()),
                balance.getVersion());
    }
}
