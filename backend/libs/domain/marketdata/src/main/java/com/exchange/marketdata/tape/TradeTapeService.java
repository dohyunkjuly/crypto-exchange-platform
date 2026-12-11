package com.exchange.marketdata.tape;

import com.exchange.marketdata.candle.Market;
import java.util.List;
import org.springframework.stereotype.Service;

@Service
public class TradeTapeService {

    public static final int MAX_TRADES = TradeTape.CAPACITY;

    private final TradeTapeRepository tapes;

    public TradeTapeService(TradeTapeRepository tapes) {
        this.tapes = tapes;
    }

    public List<PublicTrade> recent(Market market, String symbol, int limit) {
        int wanted = clamp(limit);
        return tapes.find(market, symbol)
                .map(TradeTape::getTrades)
                .map(stored -> newestFirst(stored, wanted))
                .orElseGet(List::of);
    }

    private static List<PublicTrade> newestFirst(List<PublicTrade> stored, int wanted) {
        if (stored == null || stored.isEmpty()) {
            return List.of();
        }
        List<PublicTrade> tail = stored.size() <= wanted
                ? stored
                : stored.subList(stored.size() - wanted, stored.size());
        return List.copyOf(tail).reversed();
    }

    private static int clamp(int limit) {
        if (limit <= 0) {
            throw new IllegalArgumentException("limit must be positive, was " + limit);
        }
        return Math.min(limit, MAX_TRADES);
    }
}
