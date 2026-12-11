package com.exchange.spot.matching.book;

import com.exchange.common.money.Money;
import java.util.UUID;

public record Fill(
        UUID makerOrderId,
        long makerUserId,
        long price,
        long quantity,
        long makerRemaining,
        int makerFeeBps) {

    public boolean makerFullyFilled() {
        return makerRemaining == 0;
    }

    public long quoteQuantity() {
        return Money.multiply(price, quantity);
    }
}
