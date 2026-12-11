package com.exchange.marketdata.ticker;

import java.time.Instant;

public record Ticker(String symbol,
                     long openPrice,
                     long highPrice,
                     long lowPrice,
                     long lastPrice,
                     long priceChange,
                     int priceChangeBps,
                     long volume,
                     long quoteVolume,
                     int tradeCount,
                     Instant windowStart,
                     Instant windowEnd) {

    public static Ticker flat(String symbol, long lastPrice, Instant start, Instant end) {
        return new Ticker(symbol, lastPrice, lastPrice, lastPrice, lastPrice,
                0L, 0, 0L, 0L, 0, start, end);
    }
}
