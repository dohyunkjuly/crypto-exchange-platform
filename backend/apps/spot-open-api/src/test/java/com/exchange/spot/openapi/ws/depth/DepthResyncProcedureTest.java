package com.exchange.spot.openapi.ws.depth;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.TreeMap;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class DepthResyncProcedureTest {

    static final class ClientBook {
        final TreeMap<String, String> bids = new TreeMap<>();
        long sequence;
        int resyncs;

        void seed(long snapshotSequence, List<List<String>> snapshotBids) {
            bids.clear();
            snapshotBids.forEach(l -> bids.put(l.get(0), l.get(1)));
            sequence = snapshotSequence;
            resyncs++;
        }

        boolean apply(DepthUpdateData frame) {
            if (frame.lastSequence() <= sequence) {
                return true;
            }
            if (frame.firstSequence() > sequence + 1) {
                return false;
            }
            for (List<String> level : frame.bids()) {
                if (level.get(1).equals("0")) {
                    bids.remove(level.get(0));
                } else {
                    bids.put(level.get(0), level.get(1));
                }
            }
            sequence = frame.lastSequence();
            return true;
        }
    }

    private static DepthUpdateData frame(long first, long last, List<List<String>> bids) {
        return new DepthUpdateData("BTCUSDT", first, last, bids, List.of());
    }

    @Test
    @DisplayName("a dropped frame is detected as a gap, the client re-seeds, and the book is right again")
    void recoversFromADroppedFrame() {
        ClientBook book = new ClientBook();
        book.seed(10, List.of(List.of("100", "1"), List.of("99", "5")));

        assertThat(book.apply(frame(9, 10, List.of(List.of("100", "9"))))).isTrue();
        assertThat(book.bids.get("100")).isEqualTo("1");
        assertThat(book.apply(frame(11, 12, List.of(List.of("100", "2"))))).isTrue();
        assertThat(book.bids.get("100")).isEqualTo("2");

        assertThat(book.apply(frame(15, 15, List.of(List.of("99", "0"))))).isFalse();
        assertThat(book.bids).containsKey("99");

        book.seed(15, List.of(List.of("100", "2")));
        assertThat(book.apply(frame(16, 16, List.of(List.of("101", "4"))))).isTrue();
        assertThat(book.bids).containsOnlyKeys("100", "101");
        assertThat(book.resyncs).isEqualTo(2);
    }
}
