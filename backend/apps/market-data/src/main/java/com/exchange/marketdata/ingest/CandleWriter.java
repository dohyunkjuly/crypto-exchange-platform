package com.exchange.marketdata.ingest;

import com.exchange.marketdata.candle.Candle;
import com.exchange.marketdata.candle.CandleInterval;
import com.exchange.marketdata.candle.Market;
import java.time.Instant;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Component;

/** Volume is accumulated, so a redelivered trade must not count twice: trades at or below a bucket's watermark are dropped. */
@Component
public class CandleWriter {

    private final MongoTemplate mongo;

    public CandleWriter(MongoTemplate mongo) {
        this.mongo = mongo;
    }

    public record TradeTick(Market market, String symbol, long sequence, Instant executedAt,
                            long price, long quantity, long quoteQuantity) {
    }

    public void apply(List<TradeTick> ticks) {
        if (ticks.isEmpty()) {
            return;
        }

        Map<BucketKey, Accumulator> buckets = accumulate(ticks, readWatermarks(ticks));
        for (Map.Entry<BucketKey, Accumulator> entry : buckets.entrySet()) {
            write(entry.getKey(), entry.getValue());
        }
    }

    private Map<String, Long> readWatermarks(List<TradeTick> ticks) {
        Map<String, Set<String>> idsByCollection = new java.util.LinkedHashMap<>();
        for (TradeTick tick : ticks) {
            for (CandleInterval interval : CandleInterval.values()) {
                idsByCollection
                        .computeIfAbsent(tick.market().candleCollection(), k -> new HashSet<>())
                        .add(Candle.idOf(tick.market(), tick.symbol(), interval,
                                interval.bucketStart(tick.executedAt())));
            }
        }
        Map<String, Long> watermarks = new java.util.HashMap<>();
        idsByCollection.forEach((collection, collectionIds) ->
                mongo.find(new Query(Criteria.where("_id").in(collectionIds)),
                                Candle.class, collection)
                        .forEach(c -> watermarks.put(c.getId(), c.getLastSequence())));
        return watermarks;
    }

    private Map<BucketKey, Accumulator> accumulate(List<TradeTick> ticks,
                                                   Map<String, Long> watermarks) {
        Map<BucketKey, Accumulator> buckets = new LinkedHashMap<>();
        for (TradeTick tick : ticks) {
            for (CandleInterval interval : CandleInterval.values()) {
                Instant openTime = interval.bucketStart(tick.executedAt());
                String id = Candle.idOf(tick.market(), tick.symbol(), interval, openTime);

                Long applied = watermarks.get(id);
                if (applied != null && tick.sequence() <= applied) {
                    continue;
                }
                buckets.computeIfAbsent(
                        new BucketKey(tick.market(), tick.symbol(), interval, openTime, id),
                        key -> new Accumulator()).add(tick);
            }
        }
        return buckets;
    }

    private void write(BucketKey key, Accumulator acc) {
        Query query = new Query(Criteria.where("_id").is(key.id())
                .orOperator(Criteria.where("lastSequence").lt(acc.lastSequence),
                        Criteria.where("lastSequence").exists(false)));

        Update update = new Update()
                .setOnInsert("market", key.market())
                .setOnInsert("symbol", key.symbol())
                .setOnInsert("interval", key.interval())
                .setOnInsert("openTime", key.openTime())
                .setOnInsert("open", acc.open);

        update
                .max("high", acc.high)
                .min("low", acc.low)
                .inc("volume", acc.volume)
                .inc("quoteVolume", acc.quoteVolume)
                .inc("tradeCount", acc.tradeCount)
                .set("close", acc.close)
                .set("lastSequence", acc.lastSequence)
                .set("updatedAt", Instant.now());

        mongo.upsert(query, update, Candle.class, key.market().candleCollection());
    }

    private record BucketKey(Market market, String symbol, CandleInterval interval,
                             Instant openTime, String id) {
    }

    private static final class Accumulator {
        private long open;
        private long high = Long.MIN_VALUE;
        private long low = Long.MAX_VALUE;
        private long close;
        private long volume;
        private long quoteVolume;
        private int tradeCount;
        private long lastSequence;
        private boolean seeded;

        void add(TradeTick tick) {
            if (!seeded) {
                open = tick.price();
                seeded = true;
            }
            high = Math.max(high, tick.price());
            low = Math.min(low, tick.price());
            close = tick.price();
            volume += tick.quantity();
            quoteVolume += tick.quoteQuantity();
            tradeCount++;
            lastSequence = Math.max(lastSequence, tick.sequence());
        }
    }
}
