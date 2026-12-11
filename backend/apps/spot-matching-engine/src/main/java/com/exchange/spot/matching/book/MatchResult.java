package com.exchange.spot.matching.book;

import com.exchange.contracts.spot.v1.RejectReason;
import java.util.List;

public record MatchResult(
        List<Fill> fills,
        long restingQuantity,
        long canceledQuantity,
        RejectReason rejection,
        List<Order> expiredMakers,
        boolean takerExpiredBySelfTrade) {

    public static MatchResult rejected(RejectReason reason) {
        return new MatchResult(List.of(), 0, 0, reason, List.of(), false);
    }

    public boolean isRejected() {
        return rejection != null;
    }

    public long filledQuantity() {
        return fills.stream().mapToLong(Fill::quantity).sum();
    }

    public long filledQuoteQuantity() {
        return fills.stream().mapToLong(Fill::quoteQuantity).sum();
    }

    public boolean isRested() {
        return restingQuantity > 0;
    }
}
