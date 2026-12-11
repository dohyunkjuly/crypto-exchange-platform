package com.exchange.marketdata.ingest;

import com.exchange.marketdata.candle.Candle;
import com.exchange.marketdata.candle.CandleInterval;
import com.exchange.marketdata.candle.Market;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.SmartLifecycle;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Component;

/** Runs before the Kafka listener container: a live update must not be overwritten by a rollup that never saw its trade. */
@Component
public class CandleBackfill implements SmartLifecycle {

    private static final Logger log = LoggerFactory.getLogger(CandleBackfill.class);

    private final MongoTemplate mongo;
    private volatile boolean running;

    public CandleBackfill(MongoTemplate mongo) {
        this.mongo = mongo;
    }

    @Override
    public void start() {
        for (Market market : Market.values()) {
            String collection = market.candleCollection();
            List<String> symbols = mongo.findDistinct(
                    new Query(Criteria.where("interval").is(CandleInterval.ONE_MINUTE)),
                    "symbol", collection, Candle.class, String.class);
            for (String symbol : symbols) {
                for (CandleInterval interval : CandleInterval.values()) {
                    if (interval == CandleInterval.ONE_MINUTE
                            || mongo.exists(new Query(where(symbol, interval)), Candle.class, collection)) {
                        continue;
                    }
                    backfill(market, symbol, interval, collection);
                }
            }
        }
        running = true;
    }

    private void backfill(Market market, String symbol, CandleInterval interval, String collection) {
        Query oneMinute = new Query(where(symbol, CandleInterval.ONE_MINUTE))
                .with(Sort.by(Sort.Direction.ASC, "openTime"));
        List<Bucket> buckets;
        try (Stream<Candle> minutes = mongo.stream(oneMinute, Candle.class, collection)) {
            buckets = rollup(minutes, interval);
        }
        Instant now = Instant.now();
        for (Bucket b : buckets) {
            Update update = new Update()
                    .set("market", market).set("symbol", symbol).set("interval", interval)
                    .set("openTime", b.openTime())
                    .set("open", b.open()).set("high", b.high()).set("low", b.low()).set("close", b.close())
                    .set("volume", b.volume()).set("quoteVolume", b.quoteVolume())
                    .set("tradeCount", b.tradeCount())
                    .set("lastSequence", b.lastSequence())
                    .set("updatedAt", now);
            mongo.upsert(new Query(Criteria.where("_id").is(Candle.idOf(market, symbol, interval, b.openTime()))),
                    update, Candle.class, collection);
        }
        log.info("backfilled {} {} candles for {} from its 1m history", buckets.size(), interval.code(), symbol);
    }

    private static Criteria where(String symbol, CandleInterval interval) {
        return Criteria.where("symbol").is(symbol).and("interval").is(interval);
    }

    public record Bucket(Instant openTime, long open, long high, long low, long close,
                         long volume, long quoteVolume, int tradeCount, long lastSequence) {
    }

    static List<Bucket> rollup(Stream<Candle> oneMinuteOldestFirst, CandleInterval interval) {
        List<Bucket> out = new ArrayList<>();
        Bucket current = null;
        for (Candle c : (Iterable<Candle>) oneMinuteOldestFirst::iterator) {
            Instant open = interval.bucketStart(c.getOpenTime());
            if (current == null || !current.openTime().equals(open)) {
                if (current != null) {
                    out.add(current);
                }
                current = new Bucket(open, c.getOpen(), c.getHigh(), c.getLow(), c.getClose(),
                        c.getVolume(), c.getQuoteVolume(), c.getTradeCount(), c.getLastSequence());
            } else {
                current = new Bucket(open, current.open(),
                        Math.max(current.high(), c.getHigh()), Math.min(current.low(), c.getLow()), c.getClose(),
                        current.volume() + c.getVolume(), current.quoteVolume() + c.getQuoteVolume(),
                        current.tradeCount() + c.getTradeCount(),
                        Math.max(current.lastSequence(), c.getLastSequence()));
            }
        }
        if (current != null) {
            out.add(current);
        }
        return out;
    }

    @Override
    public void stop() {
        running = false;
    }

    @Override
    public boolean isRunning() {
        return running;
    }

    @Override
    public int getPhase() {
        return 0;
    }
}
