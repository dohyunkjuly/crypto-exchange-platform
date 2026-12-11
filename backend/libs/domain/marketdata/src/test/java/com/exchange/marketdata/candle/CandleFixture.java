package com.exchange.marketdata.candle;

import java.time.Instant;
import org.springframework.test.util.ReflectionTestUtils;

public final class CandleFixture {

    private CandleFixture() {
    }

    public static Candle candle(Market market, String symbol, CandleInterval interval,
                                Instant openTime, long open, long high, long low, long close,
                                long volume, long quoteVolume, int tradeCount) {
        Candle candle = new Candle();
        set(candle, "id", Candle.idOf(market, symbol, interval, openTime));
        set(candle, "market", market);
        set(candle, "symbol", symbol);
        set(candle, "interval", interval);
        set(candle, "openTime", openTime);
        set(candle, "open", open);
        set(candle, "high", high);
        set(candle, "low", low);
        set(candle, "close", close);
        set(candle, "volume", volume);
        set(candle, "quoteVolume", quoteVolume);
        set(candle, "tradeCount", tradeCount);
        set(candle, "updatedAt", openTime);
        return candle;
    }

    private static void set(Candle candle, String field, Object value) {
        ReflectionTestUtils.setField(candle, field, value);
    }
}
