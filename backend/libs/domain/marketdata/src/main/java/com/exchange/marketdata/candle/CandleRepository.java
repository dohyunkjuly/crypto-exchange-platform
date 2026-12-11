package com.exchange.marketdata.candle;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Repository;

@Repository
public class CandleRepository {

    private final MongoTemplate mongo;

    public CandleRepository(MongoTemplate mongo) {
        this.mongo = mongo;
    }

    public List<Candle> findRange(Market market, String symbol, CandleInterval interval,
                                  Instant from, Instant to) {
        Query query = new Query(base(symbol, interval).and("openTime").gte(from).lte(to))
                .with(Sort.by(Sort.Direction.ASC, "openTime"));
        return mongo.find(query, Candle.class, market.candleCollection());
    }

    public List<Candle> findLatest(Market market, String symbol, CandleInterval interval,
                                   int limit) {
        Query query = new Query(base(symbol, interval))
                .with(Sort.by(Sort.Direction.DESC, "openTime"))
                .limit(limit);
        return mongo.find(query, Candle.class, market.candleCollection());
    }

    public List<Candle> findLatestUpTo(Market market, String symbol, CandleInterval interval,
                                       Instant upTo, int limit) {
        Query query = new Query(base(symbol, interval).and("openTime").lte(upTo))
                .with(Sort.by(Sort.Direction.DESC, "openTime"))
                .limit(limit);
        return mongo.find(query, Candle.class, market.candleCollection());
    }

    public Optional<Candle> findMostRecent(Market market, String symbol, CandleInterval interval) {
        Query query = new Query(base(symbol, interval))
                .with(Sort.by(Sort.Direction.DESC, "openTime"))
                .limit(1);
        return mongo.find(query, Candle.class, market.candleCollection()).stream().findFirst();
    }

    public Optional<Candle> findById(Market market, String id) {
        return Optional.ofNullable(
                mongo.findById(id, Candle.class, market.candleCollection()));
    }

    private static Criteria base(String symbol, CandleInterval interval) {
        return Criteria.where("symbol").is(symbol).and("interval").is(interval);
    }
}
