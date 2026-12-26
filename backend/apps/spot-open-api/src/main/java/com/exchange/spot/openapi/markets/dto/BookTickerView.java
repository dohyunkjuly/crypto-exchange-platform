package com.exchange.spot.openapi.markets.dto;

import com.exchange.common.money.Money;
import com.exchange.marketdata.depth.Depth;
import com.exchange.marketdata.depth.DepthLevel;
import java.util.List;

public record BookTickerView(String symbol, long lastSequence, String bidPrice, String bidQuantity,
                             String askPrice, String askQuantity) {

    public static BookTickerView of(Depth depth) {
        DepthLevel bid = best(depth.bids());
        DepthLevel ask = best(depth.asks());
        return new BookTickerView(depth.symbol(), depth.lastSequence(),
                bid == null ? null : Money.toDecimal(bid.price()), bid == null ? null : Money.toDecimal(bid.quantity()),
                ask == null ? null : Money.toDecimal(ask.price()), ask == null ? null : Money.toDecimal(ask.quantity()));
    }

    public static BookTickerView empty(String symbol) {
        return new BookTickerView(symbol, 0L, null, null, null, null);
    }

    private static DepthLevel best(List<DepthLevel> side) {
        return side.isEmpty() ? null : side.get(0);
    }
}
