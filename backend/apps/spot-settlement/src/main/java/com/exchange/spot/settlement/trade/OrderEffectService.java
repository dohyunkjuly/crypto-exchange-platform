package com.exchange.spot.settlement.trade;

import com.exchange.common.money.Money;
import com.exchange.common.id.Ulid;
import com.exchange.contracts.spot.v1.OrderAmendRejected;
import com.exchange.contracts.spot.v1.OrderAmended;
import com.exchange.contracts.spot.v1.OrderCanceled;
import com.exchange.contracts.spot.v1.OrderRejected;
import com.exchange.contracts.spot.v1.TradeExecuted;
import com.exchange.spot.order.OrderLock;
import com.exchange.spot.order.OrderStatus;
import com.exchange.spot.order.SpotOrder;
import com.exchange.spot.order.SpotOrderRepository;
import com.exchange.spot.orderfilllog.SpotOrderFillLog;
import com.exchange.spot.orderfilllog.SpotOrderFillLogRepository;
import com.exchange.spot.symbol.SpotSymbol;
import com.exchange.spot.trade.SpotTrade;
import com.exchange.spot.trade.SpotTradeRepository;
import com.exchange.wallet.ledger.ReferenceType;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Applies one event to orders and trades and returns the balance mutations it implies; it never moves a balance.
 * Trades dedupe on (symbol, sequence), an order's fills on {@link SpotOrderFillLog}: one trade's two sides can
 * land in separate writes. Balance mutations are gated by neither (docs/reference/settlement-pipeline.md).
 */
@Service
public class OrderEffectService {

    private static final Logger log = LoggerFactory.getLogger(OrderEffectService.class);

    private final SpotOrderRepository spotOrders;
    private final SpotTradeRepository spotTrades;
    private final SpotOrderFillLogRepository fillLogs;
    private final FillSettledPublisher fills;

    public OrderEffectService(SpotOrderRepository spotOrders, SpotTradeRepository spotTrades,
                              SpotOrderFillLogRepository fillLogs, FillSettledPublisher fills) {
        this.spotOrders = spotOrders;
        this.spotTrades = spotTrades;
        this.fillLogs = fillLogs;
        this.fills = fills;
    }

    public record FillContribution(UUID tradeId, long fillQuantity, long fillQuoteQuantity,
                                   boolean fillsCompletely) {
    }

    public record OrderFillContribution(UUID orderId, FillContribution contribution) {
    }

    public List<OrderFillContribution> deriveFillContributions(TradeExecuted trade) {
        ResolvedTrade r = resolve(trade);
        return List.of(
                new OrderFillContribution(r.buyerOrderId(),
                        new FillContribution(r.tradeId(), trade.getQuantity(),
                                trade.getQuoteQuantity(), r.buyerFillsCompletely())),
                new OrderFillContribution(r.sellerOrderId(),
                        new FillContribution(r.tradeId(), trade.getQuantity(),
                                trade.getQuoteQuantity(), r.sellerFillsCompletely())));
    }

    @Transactional
    public void applyFillsForOrder(UUID orderId, List<FillContribution> contributions) {
        List<UUID> tradeIds = contributions.stream().map(FillContribution::tradeId).toList();
        Set<UUID> alreadyApplied = new HashSet<>(fillLogs.findExistingTradeIds(orderId, tradeIds));
        List<FillContribution> newContributions = contributions.stream()
                .filter(c -> !alreadyApplied.contains(c.tradeId()))
                .toList();
        if (newContributions.isEmpty()) {
            return;
        }

        long totalQuantity = 0;
        long totalQuoteQuantity = 0;
        boolean fillsCompletely = false;
        List<SpotOrderFillLog> logs = new ArrayList<>(newContributions.size());
        for (FillContribution c : newContributions) {
            totalQuantity += c.fillQuantity();
            totalQuoteQuantity += c.fillQuoteQuantity();
            fillsCompletely = fillsCompletely || c.fillsCompletely();
            logs.add(new SpotOrderFillLog(orderId, c.tradeId()));
        }
        fillLogs.saveAll(logs);

        int rows = spotOrders.applyFillAtomically(orderId, totalQuantity, totalQuoteQuantity,
                fillsCompletely);
        if (rows == 0) {
            throw new IllegalStateException("aggregate fill rejected as an overfill (or order "
                    + orderId + " does not exist): totalQuantity=" + totalQuantity
                    + " totalQuoteQuantity=" + totalQuoteQuantity);
        }
    }

    public record TradeToRecord(TradeExecuted trade, long sequence, Instant executedAt) {
    }

    @Transactional
    public List<BalanceMutation> recordTrades(SpotSymbol symbol, List<TradeToRecord> trades) {
        List<Long> sequences = trades.stream().map(TradeToRecord::sequence).toList();
        Set<Long> alreadyRecorded = new HashSet<>(
                spotTrades.findExistingSequences(symbol.getId(), sequences));

        List<SpotTrade> newTrades = new ArrayList<>();
        List<BalanceMutation> mutations = new ArrayList<>(trades.size() * 6);
        for (TradeToRecord t : trades) {
            TradeExecuted trade = t.trade();
            ResolvedTrade r = resolve(trade);

            int buyerFeeBps = r.takerIsBuyer() ? trade.getTakerFeeBps() : trade.getMakerFeeBps();
            int sellerFeeBps = r.takerIsBuyer() ? trade.getMakerFeeBps() : trade.getTakerFeeBps();
            long buyerFee = Money.applyBps(trade.getQuantity(), buyerFeeBps);
            long sellerFee = Money.applyBps(trade.getQuoteQuantity(), sellerFeeBps);

            if (!alreadyRecorded.contains(t.sequence())) {
                SpotTrade spotTrade = new SpotTrade(r.tradeId(), symbol.getId(), trade.getPrice(),
                        trade.getQuantity(), r.buyerOrderId(), r.sellerOrderId(), r.buyerUserId(),
                        r.sellerUserId(), !r.takerIsBuyer(), t.sequence(), t.executedAt());
                spotTrade.chargeFees(buyerFee, symbol.getBaseAssetId(),
                        sellerFee, symbol.getQuoteAssetId());
                newTrades.add(spotTrade);
            }

            String tradeIdStr = r.tradeId().toString();
            mutations.add(new BalanceMutation(BalanceMutation.Kind.SETTLE_LOCKED, r.buyerUserId(),
                    symbol.getQuoteAssetId(), trade.getQuoteQuantity(), ReferenceType.TRADE,
                    tradeIdStr, "trade:" + tradeIdStr + ":buyer:settle-lock"));
            mutations.add(new BalanceMutation(BalanceMutation.Kind.CREDIT, r.buyerUserId(),
                    symbol.getBaseAssetId(), trade.getQuantity(), ReferenceType.TRADE,
                    tradeIdStr, "trade:" + tradeIdStr + ":buyer:credit"));
            addFeeMutation(mutations, r.buyerUserId(), symbol.getBaseAssetId(), buyerFee,
                    tradeIdStr, "buyer");
            addImprovementUnlock(mutations, symbol, trade, r, tradeIdStr);
            mutations.add(new BalanceMutation(BalanceMutation.Kind.SETTLE_LOCKED, r.sellerUserId(),
                    symbol.getBaseAssetId(), trade.getQuantity(), ReferenceType.TRADE,
                    tradeIdStr, "trade:" + tradeIdStr + ":seller:settle-lock"));
            mutations.add(new BalanceMutation(BalanceMutation.Kind.CREDIT, r.sellerUserId(),
                    symbol.getQuoteAssetId(), trade.getQuoteQuantity(), ReferenceType.TRADE,
                    tradeIdStr, "trade:" + tradeIdStr + ":seller:credit"));
            addFeeMutation(mutations, r.sellerUserId(), symbol.getQuoteAssetId(), sellerFee,
                    tradeIdStr, "seller");
        }
        spotTrades.saveAll(newTrades);
        fills.publishAfterCommit(symbol.getSymbol(), newTrades);
        return mutations;
    }

    private static void addImprovementUnlock(List<BalanceMutation> mutations, SpotSymbol symbol,
                                             TradeExecuted trade, ResolvedTrade r, String tradeIdStr) {
        if (!r.takerIsBuyer() || trade.getTakerLimitPrice() <= 0) {
            return;
        }
        long improvement = symbol.notionalOf(trade.getTakerLimitPrice(), trade.getQuantity())
                - trade.getQuoteQuantity();
        if (improvement > 0) {
            mutations.add(new BalanceMutation(BalanceMutation.Kind.UNLOCK, r.buyerUserId(),
                    symbol.getQuoteAssetId(), improvement, ReferenceType.ORDER,
                    r.buyerOrderId().toString(), "trade:" + tradeIdStr + ":buyer:improvement-unlock"));
        }
    }

    private void addFeeMutation(List<BalanceMutation> mutations, Long userId, Long assetId,
                                long signedFee, String tradeIdStr, String side) {
        if (signedFee == 0) {
            return;
        }
        String idempotencyKey = "trade:" + tradeIdStr + ":" + side + ":fee";
        mutations.add(signedFee > 0
                ? new BalanceMutation(BalanceMutation.Kind.DEBIT, userId, assetId, signedFee,
                        ReferenceType.TRADE, tradeIdStr, idempotencyKey)
                : new BalanceMutation(BalanceMutation.Kind.REBATE, userId, assetId, -signedFee,
                        ReferenceType.TRADE, tradeIdStr, idempotencyKey));
    }

    @Transactional
    public List<BalanceMutation> applyReject(SpotSymbol symbol, OrderRejected rejected) {
        UUID orderId = Ulid.toUuid(rejected.getOrderId().toByteArray());
        SpotOrder order = requireOrder(orderId);
        order.setStatus(OrderStatus.REJECTED);
        order.setRejectReason(rejected.getReason().name());
        spotOrders.save(order);
        return remainingLockMutation(symbol, order, "reject");
    }

    /** Correct only because the caller applies every fill in the batch before any reject or cancel. */
    @Transactional
    public List<BalanceMutation> applyCancel(SpotSymbol symbol, OrderCanceled canceled) {
        UUID orderId = Ulid.toUuid(canceled.getOrderId().toByteArray());
        SpotOrder order = requireOrder(orderId);
        order.setStatus(OrderStatus.CANCELED);
        spotOrders.save(order);
        return remainingLockMutation(symbol, order, "cancel");
    }

    @Transactional
    public List<BalanceMutation> applyAmend(SpotSymbol symbol, OrderAmended amended, UUID commandId) {
        SpotOrder order = requireOrder(Ulid.toUuid(amended.getOrderId().toByteArray()));
        long held = OrderLock.amount(symbol, order,
                amended.hasOldPrice() ? amended.getOldPrice() : null, amended.getOldRemainingQuantity());
        long needed = OrderLock.amount(symbol, order,
                amended.hasNewPrice() ? amended.getNewPrice() : null, amended.getNewRemainingQuantity());
        order.applyAmend(amended.hasNewPrice() ? amended.getNewPrice() : null,
                amended.hasNewStopPrice() ? amended.getNewStopPrice() : null,
                amended.getNewQuantity());
        spotOrders.save(order);

        long surplus = held + amended.getAdditionalLocked() - needed;
        if (surplus < 0) {
            log.error("order {} is under-locked by {} after amend {}", order.getId(), -surplus, commandId);
        }
        return amendUnlock(symbol, order, surplus, commandId);
    }

    @Transactional
    public List<BalanceMutation> applyAmendReject(SpotSymbol symbol, OrderAmendRejected rejected,
                                                  UUID commandId) {
        SpotOrder order = requireOrder(Ulid.toUuid(rejected.getOrderId().toByteArray()));
        order.setAmendPending(false);
        spotOrders.save(order);
        return amendUnlock(symbol, order, rejected.getAdditionalLocked(), commandId);
    }

    private static List<BalanceMutation> amendUnlock(SpotSymbol symbol, SpotOrder order, long amount,
                                                     UUID commandId) {
        if (amount <= 0) {
            return List.of();
        }
        String orderIdStr = order.getId().toString();
        return List.of(new BalanceMutation(BalanceMutation.Kind.UNLOCK, order.getUserId(),
                OrderLock.assetId(symbol, order), amount, ReferenceType.ORDER, orderIdStr,
                "order:" + orderIdStr + ":amend:" + commandId + "-unlock"));
    }

    private List<BalanceMutation> remainingLockMutation(SpotSymbol symbol, SpotOrder order,
                                                         String reason) {
        Long lockAssetId = OrderLock.assetId(symbol, order);
        long remainingLock = OrderLock.amount(symbol, order);
        if (remainingLock <= 0) {
            return List.of();
        }
        String orderIdStr = order.getId().toString();
        return List.of(new BalanceMutation(BalanceMutation.Kind.UNLOCK, order.getUserId(),
                lockAssetId, remainingLock, ReferenceType.ORDER, orderIdStr,
                "order:" + orderIdStr + ":" + reason + "-unlock"));
    }

    private SpotOrder requireOrder(UUID orderId) {
        return spotOrders.findById(orderId)
                .orElseThrow(() -> new IllegalStateException("no SpotOrder for id " + orderId));
    }

    private record ResolvedTrade(UUID tradeId, UUID buyerOrderId, UUID sellerOrderId,
                                 Long buyerUserId, Long sellerUserId, boolean takerIsBuyer,
                                 boolean buyerFillsCompletely, boolean sellerFillsCompletely) {
    }

    private static ResolvedTrade resolve(TradeExecuted trade) {
        boolean takerIsBuyer =
                trade.getTakerSide() == com.exchange.contracts.spot.v1.Side.SIDE_BUY;
        UUID buyerOrderId = Ulid.toUuid(
                (takerIsBuyer ? trade.getTakerOrderId() : trade.getMakerOrderId()).toByteArray());
        UUID sellerOrderId = Ulid.toUuid(
                (takerIsBuyer ? trade.getMakerOrderId() : trade.getTakerOrderId()).toByteArray());
        Long buyerUserId = takerIsBuyer ? trade.getTakerUserId() : trade.getMakerUserId();
        Long sellerUserId = takerIsBuyer ? trade.getMakerUserId() : trade.getTakerUserId();
        com.exchange.contracts.spot.v1.OrderStatus buyerProtoStatus =
                takerIsBuyer ? trade.getTakerStatus() : trade.getMakerStatus();
        com.exchange.contracts.spot.v1.OrderStatus sellerProtoStatus =
                takerIsBuyer ? trade.getMakerStatus() : trade.getTakerStatus();
        UUID tradeId = Ulid.toUuid(trade.getTradeId().toByteArray());
        return new ResolvedTrade(tradeId, buyerOrderId, sellerOrderId, buyerUserId, sellerUserId,
                takerIsBuyer,
                buyerProtoStatus == com.exchange.contracts.spot.v1.OrderStatus.ORDER_STATUS_FILLED,
                sellerProtoStatus == com.exchange.contracts.spot.v1.OrderStatus.ORDER_STATUS_FILLED);
    }
}
