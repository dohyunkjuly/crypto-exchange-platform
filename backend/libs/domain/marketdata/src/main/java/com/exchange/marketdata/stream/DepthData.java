package com.exchange.marketdata.stream;

import com.exchange.common.money.Money;
import com.exchange.marketdata.depth.Depth;
import com.exchange.marketdata.depth.DepthLevel;
import java.util.List;

public record DepthData(String symbol,
                        long lastSequence,
                        List<Level> bids,
                        List<Level> asks) {

    public record Level(String price, String quantity) {

        static Level of(DepthLevel level) {
            return new Level(Money.toDecimal(level.price()), Money.toDecimal(level.quantity()));
        }
    }

    public static DepthData of(Depth depth) {
        return new DepthData(depth.symbol(), depth.lastSequence(),
                depth.bids().stream().map(Level::of).toList(),
                depth.asks().stream().map(Level::of).toList());
    }

    public static DepthData empty(String symbol) {
        return new DepthData(symbol, 0L, List.of(), List.of());
    }
}
