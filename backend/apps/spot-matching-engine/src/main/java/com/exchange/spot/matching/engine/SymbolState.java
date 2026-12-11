package com.exchange.spot.matching.engine;

import com.exchange.spot.matching.book.OrderBook;
import com.exchange.spot.matching.trigger.TriggerBook;
import com.google.protobuf.ByteString;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.UUID;

final class SymbolState {

    /** A count, not an age: a replay must evict exactly what the first run did. */
    static final int MAX_REMEMBERED_COMMANDS = 10_000;

    private final String symbol;

    private final int partition;

    private final OrderBook book;

    private final TriggerBook triggers = new TriggerBook();

    private final long symbolHash;

    private long sequence;

    private long lastTradePrice;

    private final LinkedHashSet<ByteString> recentCommandIds = new LinkedHashSet<>();

    SymbolState(String symbol, int partition) {
        this.symbol = symbol;
        this.partition = partition;
        this.book = new OrderBook(symbol);
        this.symbolHash = hash64(symbol);
    }

    String symbol() {
        return symbol;
    }

    int partition() {
        return partition;
    }

    OrderBook book() {
        return book;
    }

    TriggerBook triggers() {
        return triggers;
    }

    long lastTradePrice() {
        return lastTradePrice;
    }

    boolean hasTraded() {
        return lastTradePrice > 0;
    }

    void recordTrade(long price) {
        this.lastTradePrice = price;
    }

    long nextSequence() {
        return ++sequence;
    }

    long currentSequence() {
        return sequence;
    }

    boolean firstSightOf(ByteString commandId) {
        if (commandId.isEmpty()) {
            return true;
        }
        if (!recentCommandIds.add(commandId)) {
            return false;
        }
        if (recentCommandIds.size() > MAX_REMEMBERED_COMMANDS) {
            recentCommandIds.remove(recentCommandIds.iterator().next());
        }
        return true;
    }

    List<ByteString> recentCommandIds() {
        return new ArrayList<>(recentCommandIds);
    }

    void restoreCounters(long sequence, long lastTradePrice,
                         Collection<ByteString> recentCommandIds) {
        this.sequence = sequence;
        this.lastTradePrice = lastTradePrice;
        this.recentCommandIds.clear();
        this.recentCommandIds.addAll(recentCommandIds);
    }

    /** Deterministic: a random UUID would mint different ids on replay and nothing would reconcile. */
    UUID tradeId(long timestampUs) {
        long timestampMs = timestampUs / 1_000L;
        long msb = (timestampMs << 16) | ((symbolHash >>> 48) & 0xFFFFL);
        long lsb = (symbolHash & 0xFFFFFFFF00000000L) | (sequence & 0xFFFFFFFFL);
        return new UUID(msb, lsb);
    }

    private static long hash64(String value) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(value.getBytes(StandardCharsets.UTF_8));
            return ByteBuffer.wrap(digest).getLong();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is required by every JVM", e);
        }
    }
}
