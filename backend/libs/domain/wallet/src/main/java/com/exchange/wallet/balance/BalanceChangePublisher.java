package com.exchange.wallet.balance;

import com.exchange.common.kafka.Topics;
import com.exchange.contracts.spot.v1.BalanceChanged;
import com.exchange.contracts.spot.v1.Settlement;
import jakarta.annotation.PreDestroy;
import java.time.Instant;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/** After commit, never before: a rolled-back save would announce a balance that never existed. */
@Component
public class BalanceChangePublisher {

    private static final Logger log = LoggerFactory.getLogger(BalanceChangePublisher.class);

    private static final int QUEUE_CAPACITY = 10_000;

    private final KafkaTemplate<String, byte[]> kafka;

    /** One thread keeps this instance's announcements in commit order; across processes the row version does. */
    private final ThreadPoolExecutor publisher = new ThreadPoolExecutor(
            1, 1, 0L, TimeUnit.MILLISECONDS,
            new ArrayBlockingQueue<>(QUEUE_CAPACITY),
            runnable -> {
                Thread thread = new Thread(runnable, "balance-change-publisher");
                thread.setDaemon(true);
                return thread;
            },
            new ThreadPoolExecutor.DiscardOldestPolicy());

    public BalanceChangePublisher(KafkaTemplate<String, byte[]> kafka) {
        this.kafka = kafka;
    }

    /** Reads nothing now: Hibernate bumps {@code @Version} at flush, so values are final only in the callback. */
    void publishAfterCommit(Balance balance) {
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            log.warn("no active transaction; not announcing a balance change for user {}",
                    balance.getUserId());
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                submit(balance.getUserId(), balance.getAssetId(), balance.getAvailable(),
                        balance.getLocked(), balance.getVersion());
            }
        });
    }

    private void submit(Long userId, Long assetId, long available, long locked, long version) {
        publisher.execute(() -> {
            try {
                Settlement message = Settlement.newBuilder()
                        .setUserId(userId)
                        .setTimestampUs(Instant.now().toEpochMilli() * 1_000)
                        .setBalanceChanged(BalanceChanged.newBuilder()
                                .setAssetId(assetId)
                                .setFree(available)
                                .setLocked(locked)
                                .setVersion(version))
                        .build();
                // Keyed by user id, so a fill and the balance change it caused stay in order.
                kafka.send(Topics.SPOT_SETTLEMENTS, Long.toString(userId),
                        message.toByteArray());
            } catch (RuntimeException e) {
                log.warn("could not announce a balance change for user {} asset {}; the "
                        + "balance itself is committed and readable over REST", userId, assetId, e);
            }
        });
    }

    @PreDestroy
    void shutdown() {
        publisher.shutdownNow();
    }
}
