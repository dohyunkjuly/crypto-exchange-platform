package com.exchange.marketdata.candle;

import java.time.Instant;
import java.util.Objects;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

@Document
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Candle {

    @Id
    private String id;

    private Market market;

    private String symbol;
    private CandleInterval interval;

    private Instant openTime;

    private long open;
    private long high;
    private long low;
    private long close;

    private long volume;

    private long quoteVolume;

    private int tradeCount;

    /** The idempotency watermark. */
    private long lastSequence;

    private Instant updatedAt;

    public static String idOf(Market market, String symbol, CandleInterval interval,
                             Instant openTime) {
        return market.code() + ":" + symbol + ":" + interval.code() + ":"
                + openTime.toEpochMilli();
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof Candle other)) {
            return false;
        }
        return id != null && id.equals(other.id);
    }

    @Override
    public int hashCode() {
        return Objects.hashCode(getClass());
    }
}
