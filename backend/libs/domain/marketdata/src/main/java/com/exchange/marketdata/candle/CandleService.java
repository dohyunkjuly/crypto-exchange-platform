package com.exchange.marketdata.candle;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.List;
import org.springframework.stereotype.Service;

@Service
public class CandleService {

    public static final int MAX_CANDLES = 1_000;

    private final CandleRepository candles;

    public CandleService(CandleRepository candles) {
        this.candles = candles;
    }

    public List<Candle> latest(Market market, String symbol, CandleInterval interval, int limit) {
        List<Candle> newestFirst = candles.findLatest(market, symbol, interval, clamp(limit));
        return newestFirst.reversed();
    }

    public List<CandleBar> latestFilled(Market market, String symbol, CandleInterval interval,
                                        int limit, Instant end) {
        Instant last = interval.bucketStart(end);
        List<Candle> stored = candles.findLatestUpTo(market, symbol, interval, last, clamp(limit)).reversed();
        if (stored.isEmpty()) {
            return List.of();
        }
        Instant windowStart = last;
        for (int i = 1; i < clamp(limit); i++) {
            windowStart = interval.previous(windowStart);
        }
        Instant first = stored.get(0).getOpenTime().isAfter(windowStart) ? stored.get(0).getOpenTime() : windowStart;

        Map<Instant, Candle> byOpen = new HashMap<>();
        for (Candle c : stored) {
            byOpen.put(c.getOpenTime(), c);
        }
        List<CandleBar> bars = new ArrayList<>();
        long previousClose = stored.get(0).getClose();
        for (Instant at = first; !at.isAfter(last); at = interval.next(at)) {
            Candle c = byOpen.get(at);
            if (c != null) {
                bars.add(CandleBar.of(c));
                previousClose = c.getClose();
            } else if (at.isAfter(stored.get(0).getOpenTime())) {
                bars.add(CandleBar.flat(at, previousClose));
            }
        }
        return bars.size() <= clamp(limit) ? bars : bars.subList(bars.size() - clamp(limit), bars.size());
    }

    private static int clamp(int limit) {
        if (limit <= 0) {
            throw new IllegalArgumentException("limit must be positive, was " + limit);
        }
        return Math.min(limit, MAX_CANDLES);
    }
}
