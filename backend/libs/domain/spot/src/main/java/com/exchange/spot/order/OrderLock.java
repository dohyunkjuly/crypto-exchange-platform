package com.exchange.spot.order;

import com.exchange.spot.symbol.SpotSymbol;

/** One formula for the API's amend lock and settlement's release: the two must agree to the unit (docs/reference/locked-funds.md). */
public final class OrderLock {

    private OrderLock() {
    }

    public static Long assetId(SpotSymbol symbol, SpotOrder order) {
        return order.getSide() == Side.SELL ? symbol.getBaseAssetId() : symbol.getQuoteAssetId();
    }

    public static long amount(SpotSymbol symbol, SpotOrder order, Long price, long remaining) {
        if (order.getSide() == Side.SELL || order.getQuoteOrderQty() != null) {
            return remaining;
        }
        return symbol.notionalOf(price, remaining);
    }

    public static long additionalFor(SpotSymbol symbol, SpotOrder order, Long newPrice,
                                     long oldTotal, long newTotal, long filled) {
        long mostFilled = Math.min(oldTotal, newTotal);
        long extra = 0;
        for (long f : new long[] {filled, mostFilled}) {
            extra = Math.max(extra, amount(symbol, order, newPrice, newTotal - f)
                    - amount(symbol, order, order.getPrice(), oldTotal - f));
        }
        return extra;
    }

    public static long amount(SpotSymbol symbol, SpotOrder order) {
        long remaining = order.getQuoteOrderQty() != null
                ? order.getQuoteOrderQty() - order.getCumulativeQuoteQuantity()
                : order.remainingQuantity();
        return amount(symbol, order, order.getPrice(), remaining);
    }
}
