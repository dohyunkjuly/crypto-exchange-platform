package com.exchange.spot.matching.book;

import com.exchange.contracts.spot.v1.AmendRejectReason;

public record AmendResult(AmendRejectReason rejection, Order order, long oldPrice,
                          long oldRemaining, long newRemaining, boolean priorityKept,
                          MatchResult match) {

    static AmendResult rejected(AmendRejectReason reason) {
        return new AmendResult(reason, null, 0, 0, 0, false, null);
    }

    public boolean isRejected() {
        return rejection != null;
    }
}
