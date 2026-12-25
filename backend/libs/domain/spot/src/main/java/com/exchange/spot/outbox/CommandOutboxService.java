package com.exchange.spot.outbox;

import com.exchange.common.id.Ulid;
import com.exchange.common.kafka.Topics;
import com.exchange.contracts.spot.v1.Command;
import com.exchange.spot.symbol.SpotSymbol;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Commands are written in the caller's transaction and published after it commits: Kafka is never told
 * about an order the database does not have (docs/reference/delivery-guarantees.md).
 */
@Service
public class CommandOutboxService {

    private static final Logger log = LoggerFactory.getLogger(CommandOutboxService.class);

    static final int PUBLISH_TIMEOUT_SECONDS = 5;

    private final SpotCommandOutboxRepository rows;
    private final KafkaTemplate<String, byte[]> kafka;

    private final CommandOutboxPublisher publisher;

    public CommandOutboxService(SpotCommandOutboxRepository rows, KafkaTemplate<String, byte[]> kafka,
                         CommandOutboxPublisher publisher) {
        this.rows = rows;
        this.kafka = kafka;
        this.publisher = publisher;
    }

    public SpotCommandOutbox enqueue(SpotSymbol market, UUID orderId, Long userId, Command command) {
        SpotCommandOutbox row = new SpotCommandOutbox(
                Ulid.toUuid(command.getCommandId().toByteArray()),
                market.getSymbol(), market.getCommandPartition(), orderId, userId,
                command.toByteArray());
        rows.save(row);

        boolean behindAnother = orderId != null
                ? rows.hasOtherPendingForOrder(orderId, row.getId())
                : rows.hasOtherPendingForUser(userId, row.getId());
        if (behindAnother) {
            row.markBehindAnother();
        }
        return row;
    }

    public record NewOrderCommand(UUID orderId, Long userId, Command command) {
    }

    /** For orders created in this same transaction: none can have another command pending, so none is looked for. */
    public List<SpotCommandOutbox> enqueueNewOrders(SpotSymbol market, List<NewOrderCommand> commands) {
        List<SpotCommandOutbox> made = new ArrayList<>(commands.size());
        for (NewOrderCommand each : commands) {
            made.add(new SpotCommandOutbox(Ulid.toUuid(each.command().getCommandId().toByteArray()),
                    market.getSymbol(), market.getCommandPartition(), each.orderId(), each.userId(),
                    each.command().toByteArray()));
        }
        return rows.saveAll(made);
    }

    public void handOff(SpotCommandOutbox row) {
        if (row != null && !TransactionSynchronizationManager.isActualTransactionActive()) {
            publisher.submit(row);
        }
    }

    /** While true, a cancel or amend sent directly would overtake the order's own command. */
    public boolean hasPendingFor(UUID orderId) {
        return rows.hasPendingForOrder(orderId);
    }

    public boolean hasPendingForUser(Long userId) {
        return rows.hasPendingForUser(userId);
    }

    boolean publish(SpotCommandOutbox row) {
        try {
            kafka.send(Topics.SPOT_COMMANDS, row.getCommandPartition(), row.getSymbol(), row.getPayload())
                    .get(PUBLISH_TIMEOUT_SECONDS, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            log.warn("interrupted publishing command {} for {}; left for the sweeper",
                    row.getId(), row.getSymbol());
            return false;
        } catch (ExecutionException | TimeoutException | RuntimeException e) {
            log.warn("failed to publish command {} for {}; left for the sweeper",
                    row.getId(), row.getSymbol(), e);
            return false;
        }
        // If this fails the sweeper re-sends and the engine skips the duplicate. Never the other way round.
        rows.markPublished(row.getId(), Instant.now());
        return true;
    }
}
