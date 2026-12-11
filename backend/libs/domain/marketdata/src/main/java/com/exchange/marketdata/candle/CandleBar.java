package com.exchange.marketdata.candle;

import java.time.Instant;

public record CandleBar(Instant openTime, long open, long high, long low, long close,
                        long volume, long quoteVolume, int tradeCount) {

    public static CandleBar of(Candle c) {
        return new CandleBar(c.getOpenTime(), c.getOpen(), c.getHigh(), c.getLow(), c.getClose(),
                c.getVolume(), c.getQuoteVolume(), c.getTradeCount());
    }

    public static CandleBar flat(Instant openTime, long previousClose) {
        return new CandleBar(openTime, previousClose, previousClose, previousClose, previousClose, 0, 0, 0);
    }
}
