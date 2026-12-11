package com.exchange.marketdata.depth;

import com.exchange.marketdata.candle.Market;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.stereotype.Service;

@Service
public class DepthService {

    public static final int MAX_LEVELS = 5_000;

    private final DepthRepository books;

    public DepthService(DepthRepository books) {
        this.books = books;
    }

    public Optional<Depth> grouped(Market market, String symbol, long grouping, int limit) {
        return grouped(market, symbol, List.of(grouping), limit)
                .map(byGrouping -> byGrouping.get(grouping));
    }

    public Optional<Map<Long, Depth>> grouped(Market market, String symbol,
                                              Collection<Long> groupings, int limit) {
        return views(market, symbol, groupings, false, limit).map(Views::grouped);
    }

    public Optional<Views> views(Market market, String symbol, Collection<Long> groupings,
                                 boolean includeUngrouped, int limit) {
        int levels = clamp(limit);
        return books.findFull(market, symbol).map(book -> {
            Map<Long, Depth> byGrouping = new LinkedHashMap<>();
            for (Long grouping : groupings) {
                byGrouping.put(grouping, Depth.grouped(book, grouping, levels));
            }
            return new Views(Map.copyOf(byGrouping),
                    includeUngrouped ? Depth.ofFull(book, levels) : null);
        });
    }

    public record Views(Map<Long, Depth> grouped, Depth ungrouped) {

        public Depth any() {
            return ungrouped != null
                    ? ungrouped
                    : grouped.values().stream().findFirst().orElse(null);
        }
    }

    public Optional<Depth> of(Market market, String symbol, int limit) {
        int levels = clamp(limit);
        return levels <= DepthBook.TOP_LEVELS
                ? books.findTop(market, symbol).map(book -> Depth.ofTop(book, levels))
                : books.findFull(market, symbol).map(book -> Depth.ofFull(book, levels));
    }

    private static int clamp(int limit) {
        if (limit <= 0) {
            throw new IllegalArgumentException("limit must be positive, was " + limit);
        }
        return Math.min(limit, MAX_LEVELS);
    }
}
