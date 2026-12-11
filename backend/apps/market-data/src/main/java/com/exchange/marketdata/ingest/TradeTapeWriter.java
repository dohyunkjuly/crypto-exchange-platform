package com.exchange.marketdata.ingest;

import com.exchange.marketdata.candle.Market;
import com.exchange.marketdata.tape.PublicTrade;
import com.exchange.marketdata.tape.TradeTape;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Component;

@Component
public class TradeTapeWriter {

    private final MongoTemplate mongo;

    public TradeTapeWriter(MongoTemplate mongo) {
        this.mongo = mongo;
    }

    public record TapeEntry(Market market, String symbol, PublicTrade trade) {
    }

    public void apply(List<TapeEntry> entries) {
        if (entries.isEmpty()) {
            return;
        }

        Map<String, List<TapeEntry>> bySymbol = new LinkedHashMap<>();
        for (TapeEntry entry : entries) {
            bySymbol.computeIfAbsent(TradeTape.idOf(entry.market(), entry.symbol()),
                    id -> new ArrayList<>()).add(entry);
        }
        bySymbol.values().forEach(this::write);
    }

    private void write(List<TapeEntry> forSymbol) {
        TapeEntry first = forSymbol.get(0);
        List<PublicTrade> trades = forSymbol.stream().map(TapeEntry::trade).toList();
        long highestSequence = trades.get(trades.size() - 1).sequence();

        Query guard = new Query(Criteria.where("_id")
                .is(TradeTape.idOf(first.market(), first.symbol()))
                .orOperator(Criteria.where("lastSequence").lt(highestSequence),
                        Criteria.where("lastSequence").exists(false)));

        Update update = new Update()
                .setOnInsert("market", first.market())
                .setOnInsert("symbol", first.symbol())
                .set("lastSequence", highestSequence)
                .set("updatedAt", Instant.now());
        update.push("trades").slice(-TradeTape.CAPACITY).each(trades.toArray());

        try {
            mongo.upsert(guard, update, TradeTape.class, first.market().tapeCollection());
        } catch (DuplicateKeyException alreadyPast) {
            if (trades.get(0).sequence() != 1) {
                return;
            }
            Update replace = new Update()
                    .setOnInsert("market", first.market())
                    .setOnInsert("symbol", first.symbol())
                    .set("trades", trades)
                    .set("lastSequence", highestSequence)
                    .set("updatedAt", Instant.now());
            mongo.upsert(new Query(Criteria.where("_id").is(TradeTape.idOf(first.market(), first.symbol()))),
                    replace, TradeTape.class, first.market().tapeCollection());
        }
    }
}
