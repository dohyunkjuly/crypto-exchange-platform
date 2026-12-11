package com.exchange.marketdata.stream;

import com.exchange.common.money.Money;
import com.exchange.marketdata.candle.Candle;
import java.time.Instant;

public record KlineData(String symbol,
                        String interval,
                        Instant openTime,
                        Instant closeTime,
                        String open,
                        String high,
                        String low,
                        String close,
                        String volume,
                        String quoteVolume,
                        int tradeCount,
                        boolean closed) {

    public static KlineData of(Candle candle, Instant now) {
        Instant closeTime = candle.getInterval().next(candle.getOpenTime());
        return new KlineData(candle.getSymbol(),
                candle.getInterval().code(),
                candle.getOpenTime(),
                closeTime,
                Money.toDecimal(candle.getOpen()),
                Money.toDecimal(candle.getHigh()),
                Money.toDecimal(candle.getLow()),
                Money.toDecimal(candle.getClose()),
                Money.toDecimal(candle.getVolume()),
                Money.toDecimal(candle.getQuoteVolume()),
                candle.getTradeCount(),
                !closeTime.isAfter(now));
    }
}
