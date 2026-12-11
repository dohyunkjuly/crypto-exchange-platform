package com.exchange.spot.outbox;

import java.time.Duration;
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** After a market's row fails, the rest of that market waits for the next pass, so its order is kept. */
@Component
public class CommandOutboxSweeper {

    private static final Logger log = LoggerFactory.getLogger(CommandOutboxSweeper.class);

    private final SpotCommandOutboxRepository rows;
    private final CommandOutboxService outbox;
    private final Duration minAge;
    private final int batch;
    private final Duration keepPublished;

    public CommandOutboxSweeper(SpotCommandOutboxRepository rows, CommandOutboxService outbox,
                                @Value("${exchange.spot.outbox.min-age-ms:6000}") long minAgeMs,
                                @Value("${exchange.spot.outbox.batch:500}") int batch,
                                @Value("${exchange.spot.outbox.keep-published-ms:3600000}")
                                        long keepPublishedMs) {
        this.rows = rows;
        this.outbox = outbox;
        this.minAge = Duration.ofMillis(minAgeMs);
        this.batch = batch;
        this.keepPublished = Duration.ofMillis(keepPublishedMs);
    }

    @Scheduled(fixedDelayString = "${exchange.spot.outbox.sweep-ms:1000}")
    public void sweep() {
        Instant now = Instant.now();
        List<SpotCommandOutbox> due = rows.findPending(now.minus(minAge), PageRequest.of(0, batch));
        if (!due.isEmpty()) {
            publishInOrder(due);
        }
        rows.deletePublishedBefore(now.minus(keepPublished));
    }

    int publishInOrder(List<SpotCommandOutbox> due) {
        Set<String> stalled = new HashSet<>();
        int published = 0;
        for (SpotCommandOutbox row : due) {
            if (stalled.contains(row.getSymbol())) {
                continue;
            }
            if (outbox.publish(row)) {
                published++;
            } else {
                stalled.add(row.getSymbol());
            }
        }
        log.warn("outbox sweep: {} of {} overdue commands published{}", published, due.size(),
                stalled.isEmpty() ? "" : "; stalled on " + stalled);
        return published;
    }
}
