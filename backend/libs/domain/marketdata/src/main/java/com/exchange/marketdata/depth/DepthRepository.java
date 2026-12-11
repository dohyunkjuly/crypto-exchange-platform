package com.exchange.marketdata.depth;

import com.exchange.marketdata.candle.Market;
import java.util.Optional;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Repository;

@Repository
public class DepthRepository {

    private final MongoTemplate mongo;

    public DepthRepository(MongoTemplate mongo) {
        this.mongo = mongo;
    }

    public Optional<DepthBook> findTop(Market market, String symbol) {
        Query query = new Query(Criteria.where("_id").is(DepthBook.idOf(market, symbol)));
        query.fields()
                .include("symbol")
                .include("market")
                .include("topBids")
                .include("topAsks")
                .include("lastSequence");
        return Optional.ofNullable(
                mongo.findOne(query, DepthBook.class, market.depthCollection()));
    }

    public Optional<DepthBook> findFull(Market market, String symbol) {
        return Optional.ofNullable(mongo.findById(DepthBook.idOf(market, symbol),
                DepthBook.class, market.depthCollection()));
    }
}
