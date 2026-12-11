package com.exchange.marketdata.ticker;

import com.exchange.marketdata.candle.Candle;
import com.exchange.marketdata.candle.CandleInterval;
import com.exchange.marketdata.candle.CandleRepository;
import com.exchange.marketdata.candle.Market;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

@Service
public class TickerService {

    private static final CandleInterval WINDOW_UNIT = CandleInterval.ONE_HOUR;
    private static final int WINDOW_BUCKETS = 24;

    private final CandleRepository candles;
    private final Clock clock;

    @Autowired
    public TickerService(CandleRepository candles) {
        this(candles, Clock.systemUTC());
    }

    TickerService(CandleRepository candles, Clock clock) {
        this.candles = candles;
        this.clock = clock;
    }

    public Optional<Ticker> of(Market market, String symbol) {
        Instant now = clock.instant();
        Instant windowEnd = WINDOW_UNIT.bucketStart(now).plus(WINDOW_UNIT.length());
        Instant windowStart = windowEnd.minus(WINDOW_UNIT.length().multipliedBy(WINDOW_BUCKETS));

        List<Candle> window = candles.findRange(market, symbol, WINDOW_UNIT,
                windowStart, windowEnd);
        if (!window.isEmpty()) {
            return Optional.of(summarise(symbol, window, windowStart, windowEnd));
        }

        return candles.findMostRecent(market, symbol, WINDOW_UNIT)
                .map(last -> Ticker.flat(symbol, last.getClose(), windowStart, windowEnd));
    }

    private static Ticker summarise(String symbol, List<Candle> window,
                                    Instant windowStart, Instant windowEnd) {
        Candle first = window.get(0);
        Candle last = window.get(window.size() - 1);

        long high = Long.MIN_VALUE;
        long low = Long.MAX_VALUE;
        long volume = 0;
        long quoteVolume = 0;
        int trades = 0;
        for (Candle candle : window) {
            high = Math.max(high, candle.getHigh());
            low = Math.min(low, candle.getLow());
            volume += candle.getVolume();
            quoteVolume += candle.getQuoteVolume();
            trades += candle.getTradeCount();
        }

        long open = first.getOpen();
        long lastPrice = last.getClose();
        long change = lastPrice - open;
        int changeBps = open == 0 ? 0 : (int) (change * 10_000 / open);

        return new Ticker(symbol, open, high, low, lastPrice, change, changeBps,
                volume, quoteVolume, trades, windowStart, windowEnd);
    }
}
