package com.exchange.spot.matching.trigger;

import com.exchange.contracts.spot.v1.AmendRejectReason;

public record TriggerAmendResult(AmendRejectReason rejection, PendingOrder before,
                                 PendingOrder after) {

    static final TriggerAmendResult NOT_PARKED = new TriggerAmendResult(null, null, null);

    static TriggerAmendResult rejected(AmendRejectReason reason, PendingOrder order) {
        return new TriggerAmendResult(reason, order, null);
    }

    public boolean isParked() {
        return before != null;
    }

    public boolean isRejected() {
        return rejection != null;
    }
}
