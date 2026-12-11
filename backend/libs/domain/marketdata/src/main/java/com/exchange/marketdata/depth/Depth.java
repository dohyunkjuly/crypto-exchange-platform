package com.exchange.marketdata.depth;

import java.util.Comparator;
import java.util.List;
import java.util.Map;

public record Depth(String symbol,
                    List<DepthLevel> bids,
                    List<DepthLevel> asks,
                    long lastSequence) {

    private static final Comparator<DepthLevel> BEST_BID_FIRST =
            Comparator.comparingLong(DepthLevel::price).reversed();

    private static final Comparator<DepthLevel> BEST_ASK_FIRST =
            Comparator.comparingLong(DepthLevel::price);

    static Depth ofTop(DepthBook book, int limit) {
        return new Depth(book.getSymbol(),
                trim(book.getTopBids(), limit),
                trim(book.getTopAsks(), limit),
                book.getLastSequence());
    }

    static Depth grouped(DepthBook book, long grouping, int limit) {
        return new Depth(book.getSymbol(),
                bucketed(book.getBids(), BookSide.BID, grouping, BEST_BID_FIRST, limit),
                bucketed(book.getAsks(), BookSide.ASK, grouping, BEST_ASK_FIRST, limit),
                book.getLastSequence());
    }

    static Depth ofFull(DepthBook book, int limit) {
        return new Depth(book.getSymbol(),
                sorted(book.getBids(), BEST_BID_FIRST, limit),
                sorted(book.getAsks(), BEST_ASK_FIRST, limit),
                book.getLastSequence());
    }

    private static List<DepthLevel> trim(List<DepthLevel> levels, int limit) {
        if (levels == null || levels.isEmpty()) {
            return List.of();
        }
        return levels.size() <= limit ? List.copyOf(levels) : List.copyOf(levels.subList(0, limit));
    }

    private static List<DepthLevel> bucketed(Map<String, Long> levels, BookSide side,
                                             long grouping, Comparator<DepthLevel> order,
                                             int limit) {
        if (levels == null || levels.isEmpty()) {
            return List.of();
        }
        Map<Long, Long> buckets = new java.util.HashMap<>();
        levels.forEach((price, quantity) -> {
            if (quantity == null || quantity <= 0) {
                return;
            }
            buckets.merge(PriceGrouping.bucketOf(Long.parseLong(price), grouping, side),
                    quantity, Long::sum);
        });
        return buckets.entrySet().stream()
                .map(bucket -> new DepthLevel(bucket.getKey(), bucket.getValue()))
                .sorted(order)
                .limit(limit)
                .toList();
    }

    private static List<DepthLevel> sorted(Map<String, Long> levels,
                                           Comparator<DepthLevel> order, int limit) {
        if (levels == null || levels.isEmpty()) {
            return List.of();
        }
        return levels.entrySet().stream()
                .filter(entry -> entry.getValue() != null && entry.getValue() > 0)
                .map(entry -> new DepthLevel(Long.parseLong(entry.getKey()), entry.getValue()))
                .sorted(order)
                .limit(limit)
                .toList();
    }
}
