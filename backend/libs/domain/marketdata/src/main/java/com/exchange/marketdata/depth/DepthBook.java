package com.exchange.marketdata.depth;

import com.exchange.marketdata.candle.Market;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

/** Map keys are 1e8-scaled prices as strings (MongoDB forbids a dot), so key order is not price order. */
@Document
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class DepthBook {

    public static final int TOP_LEVELS = 50;

    @Id
    private String id;

    private Market market;

    private String symbol;

    private Map<String, Long> bids;

    private Map<String, Long> asks;

    private List<DepthLevel> topBids;

    private List<DepthLevel> topAsks;

    /** The idempotency watermark. */
    private long lastSequence;

    private Instant updatedAt;

    public static String idOf(Market market, String symbol) {
        return market.code() + ":" + symbol;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof DepthBook other)) {
            return false;
        }
        return id != null && id.equals(other.id);
    }

    @Override
    public int hashCode() {
        return Objects.hashCode(getClass());
    }
}
