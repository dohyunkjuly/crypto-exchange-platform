package com.exchange.marketdata.tape;

import com.exchange.marketdata.candle.Market;
import java.util.Optional;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class TradeTapeRepository {

    private final MongoTemplate mongo;

    public TradeTapeRepository(MongoTemplate mongo) {
        this.mongo = mongo;
    }

    public Optional<TradeTape> find(Market market, String symbol) {
        return Optional.ofNullable(mongo.findById(TradeTape.idOf(market, symbol),
                TradeTape.class, market.tapeCollection()));
    }
}
