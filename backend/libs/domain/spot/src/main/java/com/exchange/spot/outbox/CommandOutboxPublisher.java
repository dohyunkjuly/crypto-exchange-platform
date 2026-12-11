package com.exchange.spot.outbox;

import com.exchange.common.kafka.Topics;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;

/**
 * A command never overtakes an older one for the same order: a batch is cut where an order repeats,
 * and a row with an unstamped older sibling is left to {@link CommandOutboxSweeper}.
 */
@Component
public class CommandOutboxPublisher {

    private static final Logger log = LoggerFactory.getLogger(CommandOutboxPublisher.class);

    static final int ACK_TIMEOUT_SECONDS = 5;

    private final SpotCommandOutboxRepository rows;
    private final KafkaTemplate<String, byte[]> kafka;
    private final int batchMax;
    private final List<BlockingQueue<SpotCommandOutbox>> lanes = new ArrayList<>();
    private final List<Thread> threads = new ArrayList<>();
    private volatile boolean running = true;

    public CommandOutboxPublisher(SpotCommandOutboxRepository rows, KafkaTemplate<String, byte[]> kafka,
                                  @Value("${exchange.spot.outbox.lanes:8}") int laneCount,
                                  @Value("${exchange.spot.outbox.lane-capacity:50000}") int laneCapacity,
                                  @Value("${exchange.spot.outbox.batch-max:500}") int batchMax) {
        this.rows = rows;
        this.kafka = kafka;
        this.batchMax = batchMax;
        for (int i = 0; i < laneCount; i++) {
            lanes.add(new LinkedBlockingQueue<>(laneCapacity));
        }
    }

    @PostConstruct
    void start() {
        for (int i = 0; i < lanes.size(); i++) {
            BlockingQueue<SpotCommandOutbox> lane = lanes.get(i);
            Thread thread = new Thread(() -> drain(lane), "outbox-lane-" + i);
            thread.setDaemon(true);
            thread.start();
            threads.add(thread);
        }
    }

    @PreDestroy
    void stop() {
        running = false;
        threads.forEach(Thread::interrupt);
    }

    public boolean submit(SpotCommandOutbox row) {
        if (lanes.isEmpty()) {
            publishBatch(List.of(row));
            return true;
        }
        boolean taken = lanes.get(Math.floorMod(row.getCommandPartition(), lanes.size())).offer(row);
        if (!taken) {
            log.warn("outbox lane for partition {} is full; command {} is left for the sweeper",
                    row.getCommandPartition(), row.getId());
        }
        return taken;
    }

    private void drain(BlockingQueue<SpotCommandOutbox> lane) {
        while (running) {
            try {
                publishBatch(nextBatch(lane));
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            } catch (RuntimeException e) {
                log.error("an outbox lane could not settle a batch; its commands are left for the sweeper", e);
            }
        }
    }

    List<SpotCommandOutbox> nextBatch(BlockingQueue<SpotCommandOutbox> lane) throws InterruptedException {
        List<SpotCommandOutbox> batch = new ArrayList<>();
        Set<Object> subjects = new HashSet<>();
        SpotCommandOutbox row = lane.take();
        while (true) {
            batch.add(row);
            subjects.add(subjectOf(row));
            SpotCommandOutbox next = lane.peek();
            if (next == null || batch.size() >= batchMax || subjects.contains(subjectOf(next))) {
                return batch;
            }
            row = lane.poll();
        }
    }

    private static Object subjectOf(SpotCommandOutbox row) {
        return row.getOrderId() != null ? row.getOrderId() : "user:" + row.getUserId();
    }

    int publishBatch(List<SpotCommandOutbox> batch) {
        Map<SpotCommandOutbox, CompletableFuture<?>> sent = new LinkedHashMap<>();
        for (SpotCommandOutbox row : batch) {
            if (row.isBehindAnother() && olderStillUnpublished(row)) {
                continue;
            }
            try {
                sent.put(row, kafka.send(Topics.SPOT_COMMANDS, row.getCommandPartition(),
                        row.getSymbol(), row.getPayload()));
            } catch (RuntimeException e) {
                log.warn("could not send command {} for {}; left for the sweeper",
                        row.getId(), row.getSymbol(), e);
            }
        }

        List<UUID> acknowledged = new ArrayList<>(sent.size());
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(ACK_TIMEOUT_SECONDS);
        for (Map.Entry<SpotCommandOutbox, CompletableFuture<?>> one : sent.entrySet()) {
            try {
                one.getValue().get(Math.max(0, deadline - System.nanoTime()), TimeUnit.NANOSECONDS);
                acknowledged.add(one.getKey().getId());
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            } catch (ExecutionException | TimeoutException | RuntimeException e) {
                log.warn("command {} for {} was not acknowledged; left for the sweeper",
                        one.getKey().getId(), one.getKey().getSymbol(), e);
            }
        }
        // If this fails the sweeper re-sends and the engine skips the duplicates. Never the other way round.
        if (!acknowledged.isEmpty()) {
            rows.markPublishedAll(acknowledged, Instant.now());
        }
        return acknowledged.size();
    }

    private boolean olderStillUnpublished(SpotCommandOutbox row) {
        return row.getOrderId() != null
                ? rows.hasOlderPendingForOrder(row.getOrderId(), row.getCreatedAt(), row.getId())
                : rows.hasOlderPendingForUser(row.getUserId(), row.getCreatedAt(), row.getId());
    }
}
