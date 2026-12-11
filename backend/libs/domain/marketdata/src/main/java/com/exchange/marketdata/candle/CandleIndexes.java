package com.exchange.marketdata.candle;

import java.time.Duration;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.index.Index;
import org.springframework.stereotype.Component;

@Component
public class CandleIndexes {

    private static final Logger log = LoggerFactory.getLogger(CandleIndexes.class);

    private final MongoTemplate mongo;

    public CandleIndexes(MongoTemplate mongo) {
        this.mongo = mongo;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void ensureIndexes() {
        for (Market market : Market.values()) {
            String collection = market.candleCollection();

            mongo.indexOps(collection).createIndex(
                    new Index().on("symbol", org.springframework.data.domain.Sort.Direction.ASC)
                            .on("interval", org.springframework.data.domain.Sort.Direction.ASC)
                            .on("openTime", org.springframework.data.domain.Sort.Direction.DESC)
                            .named("idx_candles_symbol_interval_open_time"));

            log.info("candle indexes ready on {}", collection);
        }
    }
}
