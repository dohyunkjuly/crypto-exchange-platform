package com.exchange.marketdata.ingest;

import com.exchange.marketdata.candle.Market;
import com.exchange.marketdata.depth.BookSide;
import com.exchange.marketdata.depth.DepthBook;
import com.exchange.marketdata.depth.DepthLevel;
import com.exchange.marketdata.depth.DepthRepository;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.NavigableMap;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Component;

/** Levels are written as absolute quantities from the in-memory book, so only one market-data instance may run. */
@Component
public class DepthWriter {

    private static final Logger log = LoggerFactory.getLogger(DepthWriter.class);

    private final MongoTemplate mongo;
    private final DepthRepository books;
    private final LevelChangeSink changes;

    private final Map<String, SymbolBook> inMemory = new ConcurrentHashMap<>();

    public DepthWriter(MongoTemplate mongo, DepthRepository books, LevelChangeSink changes) {
        this.mongo = mongo;
        this.books = books;
        this.changes = changes;
    }

    private static final long NONE = -1;

    public record LevelDelta(Market market, String symbol, long sequence,
                             BookSide side, long price, long quantityDelta) {
    }

    public void apply(List<LevelDelta> deltas) {
        if (deltas.isEmpty()) {
            return;
        }

        Set<SymbolBook> involved = new LinkedHashSet<>();
        for (LevelDelta delta : deltas) {
            SymbolBook book = bookFor(delta.market(), delta.symbol());
            fold(book, delta);
            involved.add(book);
        }
        involved.forEach(book -> book.foldingSequence = NONE);

        for (SymbolBook book : involved) {
            write(book);
        }
    }

    private void write(SymbolBook book) {
        synchronized (book) {
            if (book.dirtyBids.isEmpty() && book.dirtyAsks.isEmpty()) {
                return;
            }
            mongo.upsert(guard(book), book.pendingUpdate(), DepthBook.class,
                    book.market.depthCollection());
            book.dirtyBids.clear();
            book.dirtyAsks.clear();
            book.storeWatermark = -1;
            // Only once the store holds them: a client must never resync from a snapshot behind the feed.
            if (!book.pendingChanges.isEmpty()) {
                changes.publish(List.copyOf(book.pendingChanges));
                book.pendingChanges.clear();
            }
        }
    }

    /** Matches only while the stored watermark is behind, so a second writer hits a duplicate key and stops. */
    private static Query guard(SymbolBook book) {
        return new Query(Criteria.where("_id").is(DepthBook.idOf(book.market, book.symbol))
                .orOperator(Criteria.where("lastSequence").lt(book.lastSequence),
                        Criteria.where("lastSequence").exists(false)));
    }

    private boolean staleMemory(SymbolBook book, long sequence) {
        if (sequence <= book.storeWatermark) {
            return false;
        }
        Optional<DepthBook> stored = books.findFull(book.market, book.symbol);
        book.storeWatermark = stored.map(DepthBook::getLastSequence).orElse(0L);
        if (sequence <= book.storeWatermark) {
            return false;
        }
        log.warn("{} book in memory (sequence {}) is ahead of the store ({}); rebuilding from the store",
                book.symbol, book.lastSequence, book.storeWatermark);
        book.reset();
        stored.ifPresent(book::restore);
        return true;
    }

    private SymbolBook bookFor(Market market, String symbol) {
        return inMemory.computeIfAbsent(DepthBook.idOf(market, symbol), id -> {
            SymbolBook book = new SymbolBook(market, symbol);
            books.findFull(market, symbol).ifPresent(book::restore);
            return book;
        });
    }

    private void fold(SymbolBook book, LevelDelta delta) {
        synchronized (book) {
            // An amend moves two levels under one sequence: the second leg is not a redelivery.
            boolean nextLeg = delta.sequence() == book.foldingSequence;
            if (!nextLeg && delta.sequence() <= book.lastSequence
                    && !staleMemory(book, delta.sequence())) {
                return;
            }
            book.foldingSequence = delta.sequence();
            NavigableMap<Long, Long> levels = book.levels(delta.side());
            long updated = levels.getOrDefault(delta.price(), 0L) + delta.quantityDelta();
            if (updated > 0) {
                levels.put(delta.price(), updated);
            } else {
                levels.remove(delta.price());
            }
            book.dirty(delta.side()).add(delta.price());
            book.lastSequence = delta.sequence();
            book.pendingChanges.add(new LevelChangeSink.LevelChange(book.market, book.symbol, delta.sequence(),
                    delta.side(), delta.price(), Math.max(updated, 0)));
        }
    }

    private static final class SymbolBook {

        private final Market market;
        private final String symbol;

        private final NavigableMap<Long, Long> bids = new TreeMap<>(Comparator.reverseOrder());
        private final NavigableMap<Long, Long> asks = new TreeMap<>();

        private final Set<Long> dirtyBids = new LinkedHashSet<>();
        private final Set<Long> dirtyAsks = new LinkedHashSet<>();
        private final List<LevelChangeSink.LevelChange> pendingChanges = new ArrayList<>();

        private long lastSequence;
        private long foldingSequence = NONE;
        private long storeWatermark = -1;

        private SymbolBook(Market market, String symbol) {
            this.market = market;
            this.symbol = symbol;
        }

        private NavigableMap<Long, Long> levels(BookSide side) {
            return side == BookSide.BID ? bids : asks;
        }

        private Set<Long> dirty(BookSide side) {
            return side == BookSide.BID ? dirtyBids : dirtyAsks;
        }

        private void reset() {
            dirtyBids.addAll(bids.keySet());
            dirtyAsks.addAll(asks.keySet());
            bids.clear();
            asks.clear();
            pendingChanges.clear();
            lastSequence = 0;
        }

        private void restore(DepthBook stored) {
            restoreSide(stored.getBids(), bids);
            restoreSide(stored.getAsks(), asks);
            lastSequence = stored.getLastSequence();
        }

        private static void restoreSide(Map<String, Long> stored, NavigableMap<Long, Long> into) {
            if (stored == null) {
                return;
            }
            stored.forEach((price, quantity) -> into.put(Long.parseLong(price), quantity));
        }

        private Update pendingUpdate() {
            Update update = new Update()
                    .setOnInsert("market", market)
                    .setOnInsert("symbol", symbol);

            stage(update, "bids", bids, dirtyBids);
            stage(update, "asks", asks, dirtyAsks);

            return update
                    .set("topBids", top(bids))
                    .set("topAsks", top(asks))
                    .set("lastSequence", lastSequence)
                    .set("updatedAt", Instant.now());
        }

        private static void stage(Update update, String field,
                                  NavigableMap<Long, Long> levels, Set<Long> dirty) {
            for (Long price : dirty) {
                Long quantity = levels.get(price);
                if (quantity == null) {
                    update.unset(field + "." + price);
                } else {
                    update.set(field + "." + price, quantity);
                }
            }
        }

        private static List<DepthLevel> top(NavigableMap<Long, Long> levels) {
            List<DepthLevel> best = new ArrayList<>(Math.min(levels.size(), DepthBook.TOP_LEVELS));
            for (Map.Entry<Long, Long> level : levels.entrySet()) {
                if (best.size() == DepthBook.TOP_LEVELS) {
                    break;
                }
                best.add(new DepthLevel(level.getKey(), level.getValue()));
            }
            return best;
        }
    }
}
