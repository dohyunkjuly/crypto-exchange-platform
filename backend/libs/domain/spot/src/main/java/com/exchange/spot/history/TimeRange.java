package com.exchange.spot.history;

import java.time.Duration;
import java.time.Instant;

public record TimeRange(Instant from, Instant to) {

    public static final Duration MAX = Duration.ofDays(90);
    public static final Duration DEFAULT = Duration.ofDays(7);

    public TimeRange {
        if (from == null || to == null || !from.isBefore(to)
                || Duration.between(from, to).compareTo(MAX) > 0) {
            throw new InvalidTimeRangeException();
        }
    }

    public static TimeRange of(Instant from, Instant to, Instant now) {
        Instant end = to == null ? now : to;
        return new TimeRange(from == null ? end.minus(DEFAULT) : from, end);
    }
}
