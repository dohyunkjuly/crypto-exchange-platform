package com.exchange.spot.matching.kafka;

import com.exchange.common.kafka.Topics;
import com.exchange.contracts.spot.v1.Command;
import com.exchange.contracts.spot.v1.BookSnapshot;
import com.exchange.contracts.spot.v1.Event;
import com.exchange.spot.matching.engine.MatchingEngine;
import com.exchange.spot.matching.snapshot.SnapshotStore;
import com.google.protobuf.InvalidProtocolBufferException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.common.TopicPartition;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.listener.ConsumerSeekAware;
import org.springframework.kafka.support.Acknowledgment;
import org.springframework.kafka.support.SendResult;
import org.springframework.stereotype.Component;

/**
 * Publish before committing the offset: commit first and a crash loses trades the book already made, publish
 * first and a crash only replays the command. Single-threaded, because the book has no lock.
 */
@Component
public class CommandConsumer implements ConsumerSeekAware {

    private static final Logger log = LoggerFactory.getLogger(CommandConsumer.class);

    private final MatchingEngine engine;
    private final KafkaTemplate<String, byte[]> kafka;
    private final SnapshotStore snapshots;
    private final ReplayTracker replay = new ReplayTracker();

    private final int snapshotEvery;

    private final long snapshotMaxIntervalMs;

    private final int publishMaxAttempts;

    private final Map<TopicPartition, Integer> sinceSnapshot = new java.util.HashMap<>();

    private final Map<TopicPartition, Long> lastSnapshotAt = new java.util.HashMap<>();

    private final List<String> partitions;

    public CommandConsumer(MatchingEngine engine, KafkaTemplate<String, byte[]> kafka,
                           SnapshotStore snapshots,
                           @Value("${engine.partitions}") List<String> partitions,
                           @Value("${engine.snapshot-every:1000}") int snapshotEvery,
                           @Value("${engine.snapshot-max-interval-ms:300000}")
                                   long snapshotMaxIntervalMs,
                           @Value("${engine.publish-max-attempts:30}") int publishMaxAttempts) {
        this.engine = engine;
        this.kafka = kafka;
        this.snapshots = snapshots;
        this.partitions = partitions;
        this.snapshotEvery = snapshotEvery;
        this.snapshotMaxIntervalMs = snapshotMaxIntervalMs;
        this.publishMaxAttempts = publishMaxAttempts;
    }

    @Override
    public void onPartitionsAssigned(Map<TopicPartition, Long> assignments,
                                     ConsumerSeekCallback callback) {
        assignments.forEach((partition, startOffset) -> {
            replay.beginReplay(partition, startOffset);

            Optional<BookSnapshot> snapshot = snapshots.latestFor(partition.partition());
            if (snapshot.isPresent()) {
                BookSnapshot restored = snapshot.get();
                engine.restore(restored);
                long resumeAt = restored.getOffset() + 1;
                log.info("restored {} from a snapshot at offset {} ({} symbols); "
                                + "replaying from {} and publishing from {}",
                        partition, restored.getOffset(), restored.getSymbolsCount(),
                        resumeAt, startOffset);
                callback.seek(partition.topic(), partition.partition(), resumeAt);
                replay.resumedAt(partition, resumeAt);
            } else {
                log.info("no snapshot for {}; rebuilding from offset 0, publishing from {}",
                        partition, startOffset);
                callback.seekToBeginning(partition.topic(), partition.partition());
                replay.resumedAt(partition, 0);
            }
        });
    }

    public Set<Integer> livePartitions() {
        Set<Integer> live = new TreeSet<>();
        for (String p : partitions) {
            TopicPartition tp = new TopicPartition(Topics.SPOT_COMMANDS, Integer.parseInt(p.trim()));
            if (replay.isLive(tp)) {
                live.add(tp.partition());
            }
        }
        return live;
    }

    @Override
    public void onPartitionsRevoked(java.util.Collection<TopicPartition> partitions) {
        partitions.forEach(replay::forget);
    }

    /** Assigned statically, never by the group coordinator: a rebalance would move a partition away from its book. */
    @KafkaListener(topicPartitions = @org.springframework.kafka.annotation.TopicPartition(
            topic = Topics.SPOT_COMMANDS,
            partitions = "#{'${engine.partitions}'.split(',')}"))
    public void onCommand(ConsumerRecord<String, byte[]> record, Acknowledgment ack) {
        TopicPartition partition = new TopicPartition(record.topic(), record.partition());
        boolean replaying = replay.isReplaying(partition, record.offset());
        replay.seen(partition, record.offset());

        Command command;
        try {
            command = Command.parseFrom(record.value());
        } catch (InvalidProtocolBufferException e) {
            log.error("skipping malformed command at {} offset {}",
                    partition, record.offset(), e);
            if (!replaying) {
                ack.acknowledge();
            }
            return;
        }

        List<Event> events = engine.handle(command, record.partition());

        if (replaying) {
            // No acknowledge: moving the committed offset backwards during a replay would destroy the boundary.
            if (record.offset() + 1 == replay.boundaryFor(partition)) {
                log.info("{} rebuilt through offset {}; now live", partition, record.offset());
            }
            return;
        }

        try {
            publishAll(partition, record.offset(), command.getSymbol(), events);
        } catch (InterruptedException e) {
            // Shutting down mid-publish: no acknowledge, and no rethrow, or Spring redelivers to a mutated book.
            Thread.currentThread().interrupt();
            log.warn("interrupted publishing {} events for {}; not committing offset {}",
                    events.size(), command.getSymbol(), record.offset(), e);
            return;
        }

        ack.acknowledge();
        maybeSnapshot(partition, record.offset());
    }

    /** Snapshot only after the offset commit, so it never holds unpublished state; on the matching thread only. */
    private void maybeSnapshot(TopicPartition partition, long offset) {
        long now = System.currentTimeMillis();
        int processed = sinceSnapshot.merge(partition, 1, Integer::sum);
        long last = lastSnapshotAt.computeIfAbsent(partition, p -> now);
        boolean due = processed >= snapshotEvery || now - last >= snapshotMaxIntervalMs;
        if (!due) {
            return;
        }
        sinceSnapshot.put(partition, 0);
        lastSnapshotAt.put(partition, now);
        snapshots.write(engine.snapshot(partition.partition(), offset, now * 1_000));
    }

    private static final long PUBLISH_RETRY_BACKOFF_MS = 1_000;

    /** Retried here, not thrown: the book is already mutated, and a redelivery would match the order a second time. */
    private void publishAll(TopicPartition partition, long offset, String symbol,
                            List<Event> events) throws InterruptedException {
        List<byte[]> unsent = new ArrayList<>(events.size());
        for (Event event : events) {
            unsent.add(event.toByteArray());
        }

        for (int attempt = 1; !unsent.isEmpty(); attempt++) {
            List<CompletableFuture<SendResult<String, byte[]>>> pending =
                    new ArrayList<>(unsent.size());
            for (byte[] payload : unsent) {
                pending.add(kafka.send(Topics.SPOT_EVENTS, symbol, payload));
            }

            List<byte[]> stillUnsent = new ArrayList<>();
            Exception lastFailure = null;
            for (int i = 0; i < pending.size(); i++) {
                try {
                    pending.get(i).get();
                } catch (ExecutionException e) {
                    stillUnsent.add(unsent.get(i));
                    lastFailure = e;
                }
            }

            if (stillUnsent.isEmpty()) {
                return;
            }

            if (attempt >= publishMaxAttempts) {
                exit(partition, offset, symbol, stillUnsent.size(), attempt, lastFailure);
                return;
            }

            log.error("failed to publish {} of {} events for {} on attempt {}; retrying",
                    stillUnsent.size(), unsent.size(), symbol, attempt, lastFailure);
            unsent = stillUnsent;
            Thread.sleep(PUBLISH_RETRY_BACKOFF_MS);
        }
    }

    /** System.exit, not an exception, which Spring would redeliver to a mutated book. */
    private void exit(TopicPartition partition, long offset, String symbol,
                      int stillUnsentCount, int attempts, Exception lastFailure) {
        log.error("giving up on publishing {} events for {} at {} offset {} after {} "
                        + "consecutive attempts; exiting so the process can be restarted "
                        + "cleanly -- this command was never acknowledged, so it will replay "
                        + "safely on the next start",
                stillUnsentCount, symbol, partition, offset, attempts, lastFailure);
        System.exit(1);
    }
}
