package com.exchange.marketdata.stream;

import com.exchange.marketdata.candle.Candle;
import com.exchange.marketdata.candle.CandleInterval;
import com.exchange.marketdata.candle.CandleService;
import com.exchange.marketdata.candle.Market;
import com.exchange.marketdata.stream.exception.StreamExceptions.InvalidIntervalException;
import java.time.Clock;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Component;

@Component
public class KlineChannel implements WsChannel {

    public static final String NAME = "kline";

    private static final int RECENT_BUCKETS = 2;

    private final CandleService candles;
    private final Clock clock;

    @org.springframework.beans.factory.annotation.Autowired
    public KlineChannel(CandleService candles) {
        this(candles, Clock.systemUTC());
    }

    KlineChannel(CandleService candles, Clock clock) {
        this.candles = candles;
        this.clock = clock;
    }

    @Override
    public String name() {
        return NAME;
    }

    @Override
    public void validate(Subscription subscription) {
        parse(subscription.interval());
    }

    @Override
    public Optional<WsMessage<?>> initialFrame(Subscription subscription) {
        return recent(subscription).stream()
                .reduce((first, second) -> second)
                .map(this::frameOf);
    }

    List<Candle> recent(Subscription subscription) {
        return candles.latest(Market.SPOT, subscription.symbol(),
                parse(subscription.interval()), RECENT_BUCKETS);
    }

    WsMessage<KlineData> frameOf(Candle candle) {
        return WsMessage.push(NAME, KlineData.of(candle, clock.instant()));
    }

    private static CandleInterval parse(String interval) {
        try {
            return CandleInterval.ofCode(interval);
        } catch (IllegalArgumentException e) {
            throw new InvalidIntervalException(interval);
        }
    }
}
