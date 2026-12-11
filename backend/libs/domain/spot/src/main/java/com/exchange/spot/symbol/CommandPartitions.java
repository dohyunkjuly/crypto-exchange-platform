package com.exchange.spot.symbol;

import com.exchange.common.kafka.Topics;
import com.exchange.spot.order.exception.OrderExceptions.MarketUnavailableException;
import java.util.List;
import org.apache.kafka.clients.admin.TopicDescription;
import org.apache.kafka.common.errors.UnknownTopicOrPartitionException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.kafka.KafkaException;
import org.springframework.kafka.core.KafkaAdmin;
import org.springframework.stereotype.Component;

/** Reads the count through the admin API, never the producer, which would auto-create a missing topic with one partition. */
@Component
public class CommandPartitions {

    private static final Logger log = LoggerFactory.getLogger(CommandPartitions.class);

    private final SpotSymbolRepository spotSymbols;
    private final KafkaAdmin kafkaAdmin;

    private volatile int knownCount;

    public CommandPartitions(SpotSymbolRepository spotSymbols, KafkaAdmin kafkaAdmin) {
        this.spotSymbols = spotSymbols;
        this.kafkaAdmin = kafkaAdmin;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void verifyEveryMarket() {
        Integer count = readCount(true);
        if (count == null) {
            return;
        }
        List<String> misplaced = spotSymbols.findAll().stream()
                .filter(market -> market.getCommandPartition() >= count)
                .map(market -> market.getSymbol() + " -> " + market.getCommandPartition())
                .toList();
        if (!misplaced.isEmpty()) {
            throw new IllegalStateException(Topics.SPOT_COMMANDS + " has " + count
                    + " partitions (0-" + (count - 1) + "), so these markets could never take an order: "
                    + misplaced + ". Fix spot_symbols.command_partition, then start again.");
        }
        log.info("every market's command partition exists on {} ({} partitions)",
                Topics.SPOT_COMMANDS, count);
    }

    public void requireExists(SpotSymbol market) {
        int partition = market.getCommandPartition();
        if (partition < knownCount) {
            return;
        }
        Integer count = readCount(false);
        if (count == null || partition < count) {
            return;
        }
        log.error("{} is configured for command partition {}, but {} has only {} -- it takes no "
                        + "orders until spot_symbols.command_partition is fixed",
                market.getSymbol(), partition, Topics.SPOT_COMMANDS, count);
        throw new MarketUnavailableException(market.getSymbol());
    }

    private Integer readCount(boolean atStartup) {
        try {
            TopicDescription topic = kafkaAdmin.describeTopics(Topics.SPOT_COMMANDS)
                    .get(Topics.SPOT_COMMANDS);
            knownCount = topic.partitions().size();
            return knownCount;
        } catch (KafkaException e) {
            if (atStartup) {
                String why = causedBy(e, UnknownTopicOrPartitionException.class)
                        ? "does not exist yet (the matching engine creates it)"
                        : "could not be read";
                log.warn("{} {}; market partitions will be checked per order instead",
                        Topics.SPOT_COMMANDS, why, e);
            }
            return null;
        }
    }

    private static boolean causedBy(Throwable e, Class<? extends Throwable> type) {
        for (Throwable t = e; t != null; t = t.getCause()) {
            if (type.isInstance(t)) {
                return true;
            }
        }
        return false;
    }
}
