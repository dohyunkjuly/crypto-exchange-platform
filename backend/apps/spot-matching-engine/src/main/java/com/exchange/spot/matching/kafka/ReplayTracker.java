package com.exchange.spot.matching.kafka;

import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.apache.kafka.common.TopicPartition;

/** A restart replays the command log with its events discarded up to the committed offset, then publishes. */
final class ReplayTracker {

    private final Map<TopicPartition, Long> liveFrom = new ConcurrentHashMap<>();

    private final Set<TopicPartition> live = ConcurrentHashMap.newKeySet();

    boolean beginReplay(TopicPartition partition, long committedOffset) {
        liveFrom.put(partition, committedOffset);
        live.remove(partition);
        return committedOffset > 0;
    }

    void seen(TopicPartition partition, long offset) {
        if (offset + 1 >= boundaryFor(partition)) {
            live.add(partition);
        }
    }

    void resumedAt(TopicPartition partition, long offset) {
        if (offset >= boundaryFor(partition)) {
            live.add(partition);
        }
    }

    boolean isLive(TopicPartition partition) {
        return live.contains(partition);
    }

    boolean isReplaying(TopicPartition partition, long offset) {
        Long boundary = liveFrom.get(partition);
        return boundary != null && offset < boundary;
    }

    long boundaryFor(TopicPartition partition) {
        return liveFrom.getOrDefault(partition, 0L);
    }

    void forget(TopicPartition partition) {
        liveFrom.remove(partition);
        live.remove(partition);
    }
}
