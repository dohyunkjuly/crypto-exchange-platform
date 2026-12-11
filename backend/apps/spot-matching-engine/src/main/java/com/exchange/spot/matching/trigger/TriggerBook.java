package com.exchange.spot.matching.trigger;

import com.exchange.contracts.spot.v1.AmendRejectReason;
import com.exchange.contracts.spot.v1.OrderType;
import com.exchange.contracts.spot.v1.Side;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.NavigableMap;
import java.util.TreeMap;
import java.util.UUID;

/** No clock, no randomness, not thread-safe: replaying the command log rebuilds it exactly. */
public final class TriggerBook {

    private final NavigableMap<Long, Map<UUID, PendingOrder>> fallTriggers = new TreeMap<>();

    private final NavigableMap<Long, Map<UUID, PendingOrder>> riseTriggers = new TreeMap<>();

    private final Map<UUID, PendingOrder> index = new HashMap<>();

    private final Map<UUID, TrailingOrder> activeTrailing = new HashMap<>();

    public void park(PendingOrder order) {
        if (isParked(order.id())) {
            throw new IllegalStateException("already parked: " + order.id());
        }
        mapFor(order.direction())
                .computeIfAbsent(order.stopPrice(), k -> new LinkedHashMap<>())
                .put(order.id(), order);
        index.put(order.id(), order);
    }

    public void activateTrailing(PendingOrder order, long currentPrice) {
        if (isParked(order.id())) {
            throw new IllegalStateException("already parked: " + order.id());
        }
        activeTrailing.put(order.id(), TrailingOrder.activate(order, currentPrice));
    }

    private boolean isParked(UUID orderId) {
        return index.containsKey(orderId) || activeTrailing.containsKey(orderId);
    }

    public static boolean wouldTriggerImmediately(PendingOrder order, long lastTradePrice) {
        if (lastTradePrice <= 0) {
            return true;
        }
        if (order.isTrailing() && order.stopPrice() <= 0) {
            return false;
        }
        return order.direction().isMetBy(lastTradePrice, order.stopPrice());
    }

    public List<PendingOrder> onPrice(long price) {
        List<PendingOrder> fired = new ArrayList<>();

        List<UUID> triggered = new ArrayList<>();
        for (TrailingOrder trailing : activeTrailing.values()) {
            trailing.ratchet(price);
            if (trailing.hasTriggered(price)) {
                triggered.add(trailing.id());
            }
        }
        for (UUID id : triggered) {
            fired.add(activeTrailing.remove(id).toPendingOrder());
        }

        NavigableMap<Long, Map<UUID, PendingOrder>> falling =
                fallTriggers.tailMap(price, true).descendingMap();
        drain(falling, fallTriggers, price, fired);

        drain(riseTriggers.headMap(price, true), riseTriggers, price, fired);

        return fired;
    }

    private void drain(NavigableMap<Long, Map<UUID, PendingOrder>> reached,
                       NavigableMap<Long, Map<UUID, PendingOrder>> source,
                       long price, List<PendingOrder> fired) {
        List<Long> emptied = new ArrayList<>();
        for (Map.Entry<Long, Map<UUID, PendingOrder>> entry : reached.entrySet()) {
            for (PendingOrder order : entry.getValue().values()) {
                index.remove(order.id());
                if (order.isTrailing()) {
                    activeTrailing.put(order.id(), TrailingOrder.activate(order, price));
                } else {
                    fired.add(order);
                }
            }
            emptied.add(entry.getKey());
        }
        emptied.forEach(source::remove);
    }

    public TriggerAmendResult amend(UUID orderId, Long newStopPrice, Long newLimitPrice,
                                    Long newQuantity, long lastTradePrice) {
        TrailingOrder trailing = activeTrailing.get(orderId);
        PendingOrder before = trailing != null ? trailing.toPendingOrder() : index.get(orderId);
        if (before == null) {
            return TriggerAmendResult.NOT_PARKED;
        }
        boolean isLimit = before.limitPrice() > 0;
        if ((before.isTrailing() && (newStopPrice != null || newLimitPrice != null))
                || (newLimitPrice != null && !isLimit)) {
            return TriggerAmendResult.rejected(
                    AmendRejectReason.AMEND_REJECT_REASON_FIELD_NOT_AMENDABLE, before);
        }
        PendingOrder after = new PendingOrder(before.id(), before.userId(), before.side(),
                before.type(), before.timeInForce(),
                newStopPrice == null ? before.stopPrice() : newStopPrice,
                newLimitPrice == null ? before.limitPrice() : newLimitPrice,
                newQuantity == null ? before.quantity() : newQuantity,
                before.makerFeeBps(), before.takerFeeBps(), before.clientOrderId(),
                before.selfTradePreventionMode(), before.trailingDeltaBps(),
                before.isQuoteQuantity());
        if (newStopPrice != null && wouldTriggerImmediately(after, lastTradePrice)) {
            return TriggerAmendResult.rejected(
                    AmendRejectReason.AMEND_REJECT_REASON_WOULD_TRIGGER_IMMEDIATELY, before);
        }
        if (trailing != null) {
            trailing.amendQuantity(after.quantity());
        } else {
            cancel(orderId);
            park(after);
        }
        return new TriggerAmendResult(null, before, after);
    }

    public PendingOrder cancel(UUID orderId) {
        PendingOrder order = index.remove(orderId);
        if (order != null) {
            NavigableMap<Long, Map<UUID, PendingOrder>> side = mapFor(order.direction());
            Map<UUID, PendingOrder> atPrice = side.get(order.stopPrice());
            if (atPrice != null) {
                atPrice.remove(orderId);
                if (atPrice.isEmpty()) {
                    side.remove(order.stopPrice());
                }
            }
            return order;
        }
        TrailingOrder trailing = activeTrailing.remove(orderId);
        return trailing == null ? null : trailing.toPendingOrder();
    }

    public List<PendingOrder> cancelAllFor(long userId) {
        return cancelAllFor(userId, null, null);
    }

    public List<PendingOrder> cancelAllFor(long userId, Side side, OrderType type) {
        List<UUID> ids = new ArrayList<>();
        index.values().stream()
                .filter(o -> o.userId() == userId)
                .filter(o -> side == null || o.side() == side)
                .filter(o -> type == null || o.type() == type)
                .map(PendingOrder::id)
                .forEach(ids::add);
        activeTrailing.values().stream()
                .filter(o -> o.userId() == userId)
                .filter(o -> side == null || o.side() == side)
                .filter(o -> type == null || o.type() == type)
                .map(TrailingOrder::id)
                .forEach(ids::add);

        List<PendingOrder> removed = new ArrayList<>();
        for (UUID id : ids) {
            PendingOrder order = cancel(id);
            if (order != null) {
                removed.add(order);
            }
        }
        return removed;
    }

    public List<PendingOrder> snapshotPending() {
        return List.copyOf(index.values());
    }

    public List<TrailingOrder> snapshotTrailing() {
        return List.copyOf(activeTrailing.values());
    }

    public void restore(List<PendingOrder> orders) {
        if (!index.isEmpty()) {
            throw new IllegalStateException("restoring into a non-empty trigger book");
        }
        orders.forEach(this::park);
    }

    public void restoreTrailing(List<TrailingOrder> orders) {
        if (!activeTrailing.isEmpty()) {
            throw new IllegalStateException("restoring into a non-empty trigger book");
        }
        orders.forEach(order -> activeTrailing.put(order.id(), order));
    }

    public PendingOrder find(UUID orderId) {
        return index.get(orderId);
    }

    public PendingOrder find(UUID orderId, long userId) {
        TrailingOrder trailing = activeTrailing.get(orderId);
        PendingOrder order = trailing != null ? trailing.toPendingOrder() : index.get(orderId);
        return order != null && order.userId() == userId ? order : null;
    }

    public int pendingCount() {
        return index.size() + activeTrailing.size();
    }

    public boolean isEmpty() {
        return index.isEmpty() && activeTrailing.isEmpty();
    }

    private NavigableMap<Long, Map<UUID, PendingOrder>> mapFor(TriggerDirection direction) {
        return direction == TriggerDirection.FALL ? fallTriggers : riseTriggers;
    }
}
