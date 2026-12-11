package com.exchange.spot.matching.book;

import com.exchange.common.money.Money;
import com.exchange.contracts.spot.v1.AmendRejectReason;
import com.exchange.contracts.spot.v1.OrderType;
import com.exchange.contracts.spot.v1.RejectReason;
import com.exchange.contracts.spot.v1.SelfTradePreventionMode;
import com.exchange.contracts.spot.v1.Side;
import com.exchange.contracts.spot.v1.TimeInForce;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.NavigableMap;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;

/**
 * Single-threaded on purpose: a lock would let arrival order interleave. No clock, no randomness: the same
 * orders always give the same book, which replay relies on.
 */
public final class OrderBook {

    private final String symbol;

    private final NavigableMap<Long, PriceLevel> bids = new TreeMap<>(Comparator.reverseOrder());

    private final NavigableMap<Long, PriceLevel> asks = new TreeMap<>();

    private final Map<UUID, Order> index = new HashMap<>();

    /** Insertion-ordered: a HashSet's order differs between JVMs and breaks replay. */
    private final Map<Long, Set<Order>> byUser = new HashMap<>();

    public OrderBook(String symbol) {
        this.symbol = symbol;
    }

    public String symbol() {
        return symbol;
    }

    public MatchResult submit(Order taker) {
        if (index.containsKey(taker.id())) {
            return MatchResult.rejected(RejectReason.REJECT_REASON_DUPLICATE_ORDER_ID);
        }

        if (taker.type() == OrderType.ORDER_TYPE_LIMIT_MAKER && wouldCross(taker)) {
            return MatchResult.rejected(RejectReason.REJECT_REASON_WOULD_TAKE);
        }

        if (taker.timeInForce() == TimeInForce.TIME_IN_FORCE_FOK) {
            RejectReason unfillable = fokRejection(taker);
            if (unfillable != null) {
                return MatchResult.rejected(unfillable);
            }
        }

        List<Fill> fills = new ArrayList<>();
        List<Order> expiredMakers = new ArrayList<>();
        boolean takerExpiredBySelfTrade = match(taker, fills, expiredMakers);

        long remaining = taker.remaining();
        if (remaining == 0) {
            return new MatchResult(fills, 0, 0, null, expiredMakers, false);
        }

        if (takerExpiredBySelfTrade) {
            return new MatchResult(fills, 0, remaining, null, expiredMakers, true);
        }

        boolean rests = !taker.isMarket()
                && taker.timeInForce() != TimeInForce.TIME_IN_FORCE_IOC
                && taker.timeInForce() != TimeInForce.TIME_IN_FORCE_FOK;

        if (rests) {
            rest(taker);
            return new MatchResult(fills, remaining, 0, null, expiredMakers, false);
        }
        return new MatchResult(fills, 0, remaining, null, expiredMakers, false);
    }

    private boolean match(Order taker, List<Fill> fills, List<Order> expiredMakers) {
        NavigableMap<Long, PriceLevel> opposite = taker.side() == Side.SIDE_BUY ? asks : bids;
        SelfTradePreventionMode stp = taker.selfTradePreventionMode();

        while (taker.remaining() > 0 && !opposite.isEmpty()) {
            Map.Entry<Long, PriceLevel> best = opposite.firstEntry();
            if (!crosses(taker, best.getKey())) {
                break;
            }

            PriceLevel level = best.getValue();
            Iterator<Order> makers = level.orders().iterator();

            while (makers.hasNext() && taker.remaining() > 0) {
                Order maker = makers.next();

                if (maker.sameUserAs(taker)) {
                    if (stp != SelfTradePreventionMode.SELF_TRADE_PREVENTION_MODE_EXPIRE_TAKER) {
                        makers.remove();
                        level.reduceTotal(maker.remaining());
                        untrack(maker);
                        expiredMakers.add(maker);
                    }
                    if (stp != SelfTradePreventionMode.SELF_TRADE_PREVENTION_MODE_EXPIRE_MAKER) {
                        if (level.isEmpty()) {
                            opposite.remove(best.getKey());
                        }
                        return true;
                    }
                    continue;
                }

                long quantity = taker.isQuoteQuantity()
                        ? Math.min(maker.remaining(), Money.divide(taker.remaining(), level.price()))
                        : Math.min(taker.remaining(), maker.remaining());
                if (quantity == 0) {
                    return false;
                }
                taker.reduce(taker.isQuoteQuantity() ? Money.multiply(level.price(), quantity) : quantity);
                maker.reduce(quantity);
                level.reduceTotal(quantity);

                // level.price(), not taker.price(): the price improvement is the taker's.
                fills.add(new Fill(maker.id(), maker.userId(),
                        level.price(), quantity, maker.remaining(), maker.makerFeeBps()));

                if (maker.isFilled()) {
                    makers.remove();
                    untrack(maker);
                }
            }

            if (level.isEmpty()) {
                opposite.remove(best.getKey());
            }
        }
        return false;
    }

    private void rest(Order order) {
        NavigableMap<Long, PriceLevel> side =
                order.side() == Side.SIDE_BUY ? bids : asks;
        side.computeIfAbsent(order.price(), PriceLevel::new).add(order);
        track(order);
    }

    public AmendResult amend(UUID orderId, Long newPrice, Long newQuantity) {
        Order order = index.get(orderId);
        if (order == null) {
            return AmendResult.rejected(AmendRejectReason.AMEND_REJECT_REASON_ORDER_NOT_FOUND);
        }
        long price = newPrice == null ? order.price() : newPrice;
        long quantity = newQuantity == null ? order.quantity() : newQuantity;
        if (quantity <= order.filled()) {
            return AmendResult.rejected(
                    AmendRejectReason.AMEND_REJECT_REASON_QUANTITY_NOT_ABOVE_FILLED);
        }
        long oldPrice = order.price();
        long oldRemaining = order.remaining();
        long newRemaining = quantity - order.filled();

        if (price == oldPrice && newRemaining <= oldRemaining) {
            order.reduceQuantityTo(quantity);
            levelOf(order).reduceTotal(oldRemaining - newRemaining);
            return new AmendResult(null, order, oldPrice, oldRemaining, newRemaining, true, null);
        }

        Order replacement = Order.restored(order.id(), order.userId(), order.side(), order.type(),
                order.timeInForce(), price, quantity, newRemaining, order.makerFeeBps(),
                order.takerFeeBps(), order.selfTradePreventionMode());
        if (replacement.type() == OrderType.ORDER_TYPE_LIMIT_MAKER && wouldCross(replacement)) {
            return AmendResult.rejected(AmendRejectReason.AMEND_REJECT_REASON_WOULD_TAKE);
        }
        cancel(orderId);
        MatchResult match = submit(replacement);
        return new AmendResult(null, replacement, oldPrice, oldRemaining, newRemaining, false, match);
    }

    private PriceLevel levelOf(Order order) {
        return (order.side() == Side.SIDE_BUY ? bids : asks).get(order.price());
    }

    public Order cancel(UUID orderId) {
        Order order = index.get(orderId);
        if (order == null) {
            return null;
        }
        untrack(order);
        NavigableMap<Long, PriceLevel> side =
                order.side() == Side.SIDE_BUY ? bids : asks;
        PriceLevel level = side.get(order.price());
        if (level != null) {
            level.remove(orderId);
            if (level.isEmpty()) {
                side.remove(order.price());
            }
        }
        return order;
    }

    public List<Order> cancelAllFor(long userId) {
        return cancelAllFor(userId, null, null);
    }

    public List<Order> cancelAllFor(long userId, Side side, OrderType type) {
        Set<Order> mine = byUser.get(userId);
        if (mine == null) {
            return List.of();
        }
        List<Order> matching = mine.stream()
                .filter(o -> side == null || o.side() == side)
                .filter(o -> type == null || o.type() == type)
                .toList();
        for (Order order : matching) {
            cancel(order.id());
        }
        return matching;
    }

    private void track(Order order) {
        index.put(order.id(), order);
        byUser.computeIfAbsent(order.userId(), owner -> new LinkedHashSet<>()).add(order);
    }

    private void untrack(Order order) {
        index.remove(order.id());
        Set<Order> mine = byUser.get(order.userId());
        if (mine != null) {
            mine.remove(order);
            if (mine.isEmpty()) {
                byUser.remove(order.userId());
            }
        }
    }

    public Long bestBid() {
        return bids.isEmpty() ? null : bids.firstKey();
    }

    public Long bestAsk() {
        return asks.isEmpty() ? null : asks.firstKey();
    }

    public Long spread() {
        Long bid = bestBid();
        Long ask = bestAsk();
        return bid == null || ask == null ? null : ask - bid;
    }

    public List<long[]> bidDepth(int levels) {
        return depth(bids, levels);
    }

    public List<long[]> askDepth(int levels) {
        return depth(asks, levels);
    }

    private static List<long[]> depth(NavigableMap<Long, PriceLevel> side, int levels) {
        List<long[]> out = new ArrayList<>(Math.min(levels, side.size()));
        for (PriceLevel level : side.values()) {
            if (out.size() == levels) {
                break;
            }
            out.add(new long[] {level.price(), level.totalQuantity()});
        }
        return out;
    }

    /** In book order, which is the time priority: restore re-inserts in this sequence. */
    public List<Order> snapshotOrders() {
        List<Order> all = new ArrayList<>(index.size());
        bids.values().forEach(level -> all.addAll(level.orders()));
        asks.values().forEach(level -> all.addAll(level.orders()));
        return all;
    }

    public void restore(List<Order> orders) {
        if (!index.isEmpty()) {
            throw new IllegalStateException("restoring into a book that already has orders");
        }
        orders.forEach(this::rest);
    }

    public Order find(UUID orderId) {
        return index.get(orderId);
    }

    public int restingOrderCount() {
        return index.size();
    }

    public boolean isEmpty() {
        return index.isEmpty();
    }

    private static boolean crosses(Order taker, long restingPrice) {
        if (taker.isMarket()) {
            return true;
        }
        return taker.side() == Side.SIDE_BUY
                ? taker.price() >= restingPrice
                : taker.price() <= restingPrice;
    }

    private boolean wouldCross(Order order) {
        Long best = order.side() == Side.SIDE_BUY ? bestAsk() : bestBid();
        return best != null && crosses(order, best);
    }

    /** Must mirror match step for step, self-trade handling included. */
    private RejectReason fokRejection(Order taker) {
        boolean stopsAtSelfMatch = taker.selfTradePreventionMode()
                != SelfTradePreventionMode.SELF_TRADE_PREVENTION_MODE_EXPIRE_MAKER;
        NavigableMap<Long, PriceLevel> opposite = taker.side() == Side.SIDE_BUY ? asks : bids;
        long available = 0;
        for (PriceLevel level : opposite.values()) {
            if (!crosses(taker, level.price())) {
                break;
            }
            for (Order maker : level.orders()) {
                if (maker.sameUserAs(taker)) {
                    if (stopsAtSelfMatch) {
                        return RejectReason.REJECT_REASON_SELF_TRADE;
                    }
                    continue;
                }
                available += maker.remaining();
                if (available >= taker.quantity()) {
                    return null;
                }
            }
        }
        return RejectReason.REJECT_REASON_INSUFFICIENT_LIQUIDITY;
    }
}
