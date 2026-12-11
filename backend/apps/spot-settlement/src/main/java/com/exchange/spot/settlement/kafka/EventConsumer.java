package com.exchange.spot.settlement.kafka;

import com.exchange.common.id.Ulid;
import com.exchange.common.kafka.Topics;
import com.exchange.contracts.spot.v1.Event;
import com.exchange.spot.settlement.trade.BalanceEffectService;
import com.exchange.spot.settlement.trade.BalanceMutation;
import com.exchange.spot.settlement.trade.OrderEffectService;
import com.exchange.spot.settlement.trade.OrderEffectService.FillContribution;
import com.exchange.spot.settlement.trade.OrderEffectService.OrderFillContribution;
import com.exchange.spot.settlement.trade.OrderEffectService.TradeToRecord;
import com.exchange.spot.symbol.SpotSymbol;
import com.exchange.spot.symbol.SpotSymbolRepository;
import com.google.protobuf.InvalidProtocolBufferException;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.ThreadLocalRandom;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.CannotAcquireLockException;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.support.Acknowledgment;
import org.springframework.stereotype.Component;

/**
 * Applies {@code exchange.spot.events.v1} batches to orders and wallets (docs/reference/settlement-pipeline.md).
 * The step order in {@link #onEvents} must not change: amends, trades, fills with their balances, then rejects and
 * cancels. A failed batch is nacked to rewind to its first record; just returning lets the next commit skip it.
 */
@Component
public class EventConsumer {

    private static final Logger log = LoggerFactory.getLogger(EventConsumer.class);

    private static final int MAX_DEADLOCK_RETRIES = 3;
    private static final long RETRY_BASE_DELAY_MS = 25;

    static final Duration RETRY_AFTER = Duration.ofMillis(500);

    private final SpotSymbolRepository spotSymbols;
    private final OrderEffectService orderEffects;
    private final BalanceEffectService balanceEffects;

    public EventConsumer(SpotSymbolRepository spotSymbols, OrderEffectService orderEffects,
                         BalanceEffectService balanceEffects) {
        this.spotSymbols = spotSymbols;
        this.orderEffects = orderEffects;
        this.balanceEffects = balanceEffects;
    }

    @KafkaListener(topics = Topics.SPOT_EVENTS)
    public void onEvents(List<ConsumerRecord<String, byte[]>> records, Acknowledgment ack) {
        List<Event> events = new ArrayList<>(records.size());
        for (ConsumerRecord<String, byte[]> record : records) {
            try {
                events.add(Event.parseFrom(record.value()));
            } catch (InvalidProtocolBufferException e) {
                log.error("skipping malformed event at partition {} offset {}",
                        record.partition(), record.offset(), e);
            }
        }

        try {
            Map<String, SpotSymbol> symbolCache = resolveSymbols(events);
            List<Event> settleable = settleable(events, symbolCache);

            dispatchGroups(groupByBalanceRow(applyAmends(settleable, symbolCache)));

            List<BalanceMutation> tradeMutations = recordTrades(settleable, symbolCache);

            List<Callable<List<BalanceMutation>>> wave = new ArrayList<>(
                    fillTasks(settleable, symbolCache));
            wave.addAll(groupTasks(groupByBalanceRow(tradeMutations)));
            runAll(wave);

            dispatchGroups(groupByBalanceRow(applyOrderStateEvents(settleable, symbolCache)));
        } catch (RuntimeException e) {
            log.error("failed to settle a batch of {} events; handing it back to be read again",
                    records.size(), e);
            ack.nack(0, RETRY_AFTER);
            return;
        }
        ack.acknowledge();
    }

    private Map<String, SpotSymbol> resolveSymbols(List<Event> events) {
        Set<String> codes = new LinkedHashSet<>();
        for (Event event : events) {
            codes.add(event.getSymbol());
        }
        Map<String, SpotSymbol> symbols = new HashMap<>();
        for (String code : codes) {
            spotSymbols.findBySymbol(code).ifPresentOrElse(symbol -> symbols.put(code, symbol),
                    () -> log.error("unknown symbol {} on the event stream; its events cannot be "
                            + "settled and are skipped", code));
        }
        return symbols;
    }

    private static List<Event> settleable(List<Event> events, Map<String, SpotSymbol> symbols) {
        List<Event> kept = new ArrayList<>(events.size());
        for (Event event : events) {
            if (!symbols.containsKey(event.getSymbol())) {
                continue;
            }
            if (event.getPayloadCase() == Event.PayloadCase.TRADE_EXECUTED
                    && event.getTradeExecuted().getTakerUserId() == event.getTradeExecuted().getMakerUserId()) {
                log.error("self-trade by user {} on {} (sequence {}) cannot be settled and is skipped",
                        event.getTradeExecuted().getTakerUserId(), event.getSymbol(), event.getSequence());
                continue;
            }
            kept.add(event);
        }
        return kept;
    }

    private List<BalanceMutation> recordTrades(List<Event> events,
                                               Map<String, SpotSymbol> symbolCache) {
        Map<String, List<TradeToRecord>> tradesBySymbol = new LinkedHashMap<>();
        for (Event event : events) {
            if (event.getPayloadCase() != Event.PayloadCase.TRADE_EXECUTED) {
                continue;
            }
            tradesBySymbol.computeIfAbsent(event.getSymbol(), key -> new ArrayList<>())
                    .add(new TradeToRecord(event.getTradeExecuted(), event.getSequence(),
                            microsToInstant(event.getTimestampUs())));
        }

        List<Callable<List<BalanceMutation>>> tasks = new ArrayList<>(tradesBySymbol.size());
        for (Map.Entry<String, List<TradeToRecord>> entry : tradesBySymbol.entrySet()) {
            SpotSymbol symbol = symbolCache.get(entry.getKey());
            List<TradeToRecord> trades = entry.getValue();
            tasks.add(() -> orderEffects.recordTrades(symbol, trades));
        }
        return runAll(tasks);
    }

    private List<Callable<List<BalanceMutation>>> fillTasks(List<Event> events,
                                                            Map<String, SpotSymbol> symbolCache) {
        Map<UUID, List<FillContribution>> fillsByOrder = new LinkedHashMap<>();
        for (Event event : events) {
            if (event.getPayloadCase() != Event.PayloadCase.TRADE_EXECUTED) {
                continue;
            }
            for (OrderFillContribution ofc
                    : orderEffects.deriveFillContributions(event.getTradeExecuted())) {
                fillsByOrder.computeIfAbsent(ofc.orderId(), key -> new ArrayList<>())
                        .add(ofc.contribution());
            }
        }

        List<Callable<List<BalanceMutation>>> tasks = new ArrayList<>(fillsByOrder.size());
        for (Map.Entry<UUID, List<FillContribution>> entry : fillsByOrder.entrySet()) {
            UUID orderId = entry.getKey();
            List<FillContribution> contributions = entry.getValue();
            tasks.add(() -> {
                orderEffects.applyFillsForOrder(orderId, contributions);
                return List.of();
            });
        }
        return tasks;
    }

    private Collection<List<BalanceMutation>> groupByBalanceRow(List<BalanceMutation> mutations) {
        Map<GroupKey, List<BalanceMutation>> grouped = new LinkedHashMap<>();
        for (BalanceMutation mutation : mutations) {
            grouped.computeIfAbsent(new GroupKey(mutation.userId(), mutation.assetId()),
                    key -> new ArrayList<>()).add(mutation);
        }
        return grouped.values();
    }

    private List<Callable<List<BalanceMutation>>> groupTasks(
            Collection<List<BalanceMutation>> groups) {
        List<Callable<List<BalanceMutation>>> tasks = new ArrayList<>(groups.size());
        for (List<BalanceMutation> group : groups) {
            tasks.add(() -> {
                balanceEffects.applyGroup(group);
                return List.of();
            });
        }
        return tasks;
    }

    /** Before any fill: a fill after an amend to a larger size would be refused as an overfill against the old one. */
    private List<BalanceMutation> applyAmends(List<Event> events, Map<String, SpotSymbol> symbolCache) {
        List<Callable<List<BalanceMutation>>> tasks = new ArrayList<>();
        for (Event event : events) {
            SpotSymbol symbol = symbolCache.get(event.getSymbol());
            switch (event.getPayloadCase()) {
                case ORDER_AMENDED -> tasks.add(() -> orderEffects.applyAmend(symbol,
                        event.getOrderAmended(), Ulid.toUuid(event.getCommandId().toByteArray())));
                case ORDER_AMEND_REJECTED -> tasks.add(() -> orderEffects.applyAmendReject(symbol,
                        event.getOrderAmendRejected(), Ulid.toUuid(event.getCommandId().toByteArray())));
                default -> {
                }
            }
        }
        return runAll(tasks);
    }

    private List<BalanceMutation> applyOrderStateEvents(
            List<Event> events, Map<String, SpotSymbol> symbolCache) {
        List<Callable<List<BalanceMutation>>> tasks = new ArrayList<>();
        for (Event event : events) {
            SpotSymbol symbol = symbolCache.get(event.getSymbol());
            switch (event.getPayloadCase()) {
                case ORDER_REJECTED -> {
                    var rejected = event.getOrderRejected();
                    tasks.add(() -> orderEffects.applyReject(symbol, rejected));
                }
                case ORDER_CANCELED -> {
                    var canceled = event.getOrderCanceled();
                    tasks.add(() -> orderEffects.applyCancel(symbol, canceled));
                }
                case TRADE_EXECUTED, ORDER_ACCEPTED, ORDER_AMENDED, ORDER_AMEND_REJECTED,
                     PAYLOAD_NOT_SET -> {
                }
            }
        }
        return runAll(tasks);
    }

    private void dispatchGroups(Collection<List<BalanceMutation>> groups) {
        runAll(groupTasks(groups));
    }

    private List<BalanceMutation> runAll(List<Callable<List<BalanceMutation>>> tasks) {
        List<BalanceMutation> results = new ArrayList<>();
        try (ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor()) {
            List<Future<List<BalanceMutation>>> futures = new ArrayList<>(tasks.size());
            for (Callable<List<BalanceMutation>> task : tasks) {
                futures.add(executor.submit(withDeadlockRetry(task)));
            }
            for (Future<List<BalanceMutation>> future : futures) {
                try {
                    results.addAll(future.get());
                } catch (ExecutionException e) {
                    Throwable cause = e.getCause();
                    if (cause instanceof RuntimeException runtimeException) {
                        throw runtimeException;
                    }
                    throw new IllegalStateException("settlement task failed", cause);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    throw new IllegalStateException("interrupted settling a batch", e);
                }
            }
        }
        return results;
    }

    private static Callable<List<BalanceMutation>> withDeadlockRetry(
            Callable<List<BalanceMutation>> task) {
        return () -> {
            int attempt = 0;
            while (true) {
                try {
                    return task.call();
                } catch (CannotAcquireLockException e) {
                    attempt++;
                    if (attempt > MAX_DEADLOCK_RETRIES) {
                        throw e;
                    }
                    long delayMs = RETRY_BASE_DELAY_MS * (1L << (attempt - 1))
                            + ThreadLocalRandom.current().nextLong(RETRY_BASE_DELAY_MS);
                    try {
                        Thread.sleep(delayMs);
                    } catch (InterruptedException ie) {
                        Thread.currentThread().interrupt();
                        throw ie;
                    }
                }
            }
        };
    }

    private static Instant microsToInstant(long timestampUs) {
        return Instant.EPOCH.plus(timestampUs, ChronoUnit.MICROS);
    }

    private record GroupKey(Long userId, Long assetId) {
    }
}
