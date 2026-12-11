package com.exchange.marketdata.testsupport;

import com.exchange.marketdata.candle.Market;
import java.util.Collection;
import java.util.List;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;

public final class SeededMarketData {

    private SeededMarketData() {
    }

    public static void purge(ConfigurableApplicationContext ctx, Collection<String> symbols) {
        purge(ctx.getBean(MongoTemplate.class), symbols);
    }

    public static void purge(ConfigurableApplicationContext ctx, String symbol) {
        purge(ctx, List.of(symbol));
    }

    public static void purge(MongoTemplate mongo, Collection<String> symbols) {
        if (symbols.isEmpty()) {
            return;
        }
        Query bySymbol = new Query(Criteria.where("symbol").in(symbols));
        for (Market market : Market.values()) {
            remove(mongo, bySymbol, market.candleCollection());
            remove(mongo, bySymbol, market.depthCollection());
        }
    }

    private static void remove(MongoTemplate mongo, Query query, String collection) {
        try {
            mongo.remove(query, collection);
        } catch (RuntimeException e) {
            System.err.println("could not purge " + collection + ": " + e.getMessage());
        }
    }
}
