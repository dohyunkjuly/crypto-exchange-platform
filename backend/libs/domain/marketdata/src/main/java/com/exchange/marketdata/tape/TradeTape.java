package com.exchange.marketdata.tape;

import com.exchange.marketdata.candle.Market;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

@Document
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class TradeTape {

    public static final int CAPACITY = 200;

    @Id
    private String id;

    private Market market;
    private String symbol;

    private List<PublicTrade> trades;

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
        if (!(o instanceof TradeTape other)) {
            return false;
        }
        return id != null && id.equals(other.id);
    }

    @Override
    public int hashCode() {
        return Objects.hashCode(getClass());
    }
}
