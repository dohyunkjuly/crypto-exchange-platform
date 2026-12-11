package com.exchange.marketdata.depth;

import com.exchange.marketdata.candle.Market;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.test.util.ReflectionTestUtils;

public final class DepthBookFixture {

    private DepthBookFixture() {
    }

    public static DepthBook top(Market market, String symbol, long lastSequence,
                                List<DepthLevel> topBids, List<DepthLevel> topAsks) {
        DepthBook book = base(market, symbol, lastSequence);
        set(book, "topBids", topBids);
        set(book, "topAsks", topAsks);
        return book;
    }

    public static DepthBook full(Market market, String symbol, long lastSequence,
                                 Map<String, Long> bids, Map<String, Long> asks) {
        DepthBook book = base(market, symbol, lastSequence);
        set(book, "bids", bids);
        set(book, "asks", asks);
        return book;
    }

    public static Map<String, Long> levels(Object... priceThenQuantity) {
        Map<String, Long> levels = new LinkedHashMap<>();
        for (int i = 0; i < priceThenQuantity.length; i += 2) {
            levels.put(String.valueOf(priceThenQuantity[i]), (Long) priceThenQuantity[i + 1]);
        }
        return levels;
    }

    private static DepthBook base(Market market, String symbol, long lastSequence) {
        DepthBook book = new DepthBook();
        set(book, "id", DepthBook.idOf(market, symbol));
        set(book, "market", market);
        set(book, "symbol", symbol);
        set(book, "lastSequence", lastSequence);
        set(book, "updatedAt", Instant.EPOCH);
        return book;
    }

    private static void set(DepthBook book, String field, Object value) {
        ReflectionTestUtils.setField(book, field, value);
    }
}
