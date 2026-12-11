package com.exchange.marketdata.candle;

import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;

/** Never rename a {@code code}: it is on the wire and in every candle's id. */
public enum CandleInterval {

    ONE_MINUTE("1m", Duration.ofMinutes(1)),
    FIVE_MINUTES("5m", Duration.ofMinutes(5)),
    FIFTEEN_MINUTES("15m", Duration.ofMinutes(15)),
    THIRTY_MINUTES("30m", Duration.ofMinutes(30)),
    ONE_HOUR("1h", Duration.ofHours(1)),
    TWO_HOURS("2h", Duration.ofHours(2)),
    FOUR_HOURS("4h", Duration.ofHours(4)),
    SIX_HOURS("6h", Duration.ofHours(6)),
    EIGHT_HOURS("8h", Duration.ofHours(8)),
    TWELVE_HOURS("12h", Duration.ofHours(12)),
    ONE_DAY("1d", Duration.ofDays(1)),
    ONE_MONTH("1M", Duration.ofDays(30));

    private final String code;
    private final Duration length;

    CandleInterval(String code, Duration length) {
        this.code = code;
        this.length = length;
    }

    public String code() {
        return code;
    }

    /** Nominal for {@link #ONE_MONTH}; step buckets with {@link #next}, never by adding this. */
    public Duration length() {
        return length;
    }

    public Instant previous(Instant bucketStart) {
        if (this == ONE_MONTH) {
            return bucketStart.atZone(ZoneOffset.UTC).minusMonths(1).toInstant();
        }
        return bucketStart.minus(length);
    }

    public Instant next(Instant bucketStart) {
        if (this == ONE_MONTH) {
            return bucketStart.atZone(ZoneOffset.UTC).plusMonths(1).toInstant();
        }
        return bucketStart.plus(length);
    }

    public Instant bucketStart(Instant at) {
        if (this == ONE_MONTH) {
            ZonedDateTime utc = at.atZone(ZoneOffset.UTC);
            return utc.withDayOfMonth(1).truncatedTo(java.time.temporal.ChronoUnit.DAYS).toInstant();
        }
        long lengthMs = length.toMillis();
        return Instant.ofEpochMilli(Math.floorDiv(at.toEpochMilli(), lengthMs) * lengthMs);
    }

    public static CandleInterval ofCode(String code) {
        for (CandleInterval interval : values()) {
            if (interval.code.equals(code)) {
                return interval;
            }
        }
        throw new IllegalArgumentException("unknown candle interval: " + code);
    }
}
