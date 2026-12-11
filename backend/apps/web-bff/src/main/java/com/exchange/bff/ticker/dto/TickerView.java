package com.exchange.bff.ticker.dto;

import com.exchange.common.money.Money;
import com.exchange.marketdata.ticker.Ticker;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;

public record TickerView(String symbol,
                         String lastPrice,
                         String openPrice,
                         String highPrice,
                         String lowPrice,
                         String priceChange,
                         String priceChangePercent,
                         String volume,
                         String quoteVolume,
                         int tradeCount,
                         Instant windowStart,
                         Instant windowEnd) {

    public static TickerView of(Ticker ticker) {
        return new TickerView(ticker.symbol(),
                Money.toDecimal(ticker.lastPrice()),
                Money.toDecimal(ticker.openPrice()),
                Money.toDecimal(ticker.highPrice()),
                Money.toDecimal(ticker.lowPrice()),
                Money.toDecimal(ticker.priceChange()),
                percent(ticker.priceChangeBps()),
                Money.toDecimal(ticker.volume()),
                Money.toDecimal(ticker.quoteVolume()),
                ticker.tradeCount(),
                ticker.windowStart(),
                ticker.windowEnd());
    }

    private static String percent(int bps) {
        return BigDecimal.valueOf(bps, 2).setScale(2, RoundingMode.HALF_UP).toPlainString();
    }
}
