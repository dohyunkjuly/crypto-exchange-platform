package com.exchange.spot.openapi.ws;

import java.time.Instant;

final class InboundBudget {

    private final int perSecond;
    private final int graceSeconds;
    private long windowSecond = Long.MIN_VALUE;
    private int inWindow;
    private boolean exceededInWindow;
    private long overSince = -1;

    InboundBudget(int perSecond, int graceSeconds) {
        this.perSecond = perSecond;
        this.graceSeconds = graceSeconds;
    }

    enum Verdict { ALLOW, REFUSE, DISCONNECT }

    Verdict onMessage(Instant now) {
        long second = now.getEpochSecond();
        if (second != windowSecond) {
            if (!exceededInWindow || second - windowSecond > 1) {
                overSince = -1;
            }
            windowSecond = second;
            inWindow = 0;
            exceededInWindow = false;
        }
        inWindow++;
        if (inWindow <= perSecond) {
            return Verdict.ALLOW;
        }
        exceededInWindow = true;
        if (overSince < 0) {
            overSince = second;
        }
        return second - overSince >= graceSeconds ? Verdict.DISCONNECT : Verdict.REFUSE;
    }
}
