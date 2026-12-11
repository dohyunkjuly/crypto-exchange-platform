package com.exchange.spot.matching.trigger;

import com.exchange.common.money.Money;
import com.exchange.contracts.spot.v1.OrderType;
import com.exchange.contracts.spot.v1.SelfTradePreventionMode;
import com.exchange.contracts.spot.v1.Side;
import com.exchange.contracts.spot.v1.TimeInForce;
import java.util.UUID;

public final class TrailingOrder {

    private final UUID id;
    private final long userId;
    private final Side side;
    private final OrderType type;
    private final TimeInForce timeInForce;
    private final long limitPrice;
    private long quantity;
    private final int makerFeeBps;
    private final int takerFeeBps;
    private final String clientOrderId;
    private final SelfTradePreventionMode selfTradePreventionMode;
    private final int trailingDeltaBps;
    private final boolean quoteQuantity;
    private final TriggerDirection direction;

    private long extremePrice;

    public TrailingOrder(UUID id, long userId, Side side, OrderType type,
                         TimeInForce timeInForce, long limitPrice, long quantity,
                         int makerFeeBps, int takerFeeBps, String clientOrderId,
                         SelfTradePreventionMode selfTradePreventionMode,
                         int trailingDeltaBps, boolean quoteQuantity, long extremePrice) {
        this.id = id;
        this.userId = userId;
        this.side = side;
        this.type = type;
        this.timeInForce = timeInForce;
        this.limitPrice = limitPrice;
        this.quantity = quantity;
        this.makerFeeBps = makerFeeBps;
        this.takerFeeBps = takerFeeBps;
        this.clientOrderId = clientOrderId;
        this.selfTradePreventionMode = selfTradePreventionMode;
        this.trailingDeltaBps = trailingDeltaBps;
        this.quoteQuantity = quoteQuantity;
        this.direction = TriggerDirection.of(type, side);
        this.extremePrice = extremePrice;
    }

    static TrailingOrder activate(PendingOrder order, long initialPrice) {
        return new TrailingOrder(order.id(), order.userId(), order.side(), order.type(),
                order.timeInForce(), order.limitPrice(), order.quantity(),
                order.makerFeeBps(), order.takerFeeBps(), order.clientOrderId(),
                order.selfTradePreventionMode(), order.trailingDeltaBps(),
                order.isQuoteQuantity(), initialPrice);
    }

    public UUID id() {
        return id;
    }

    public long userId() {
        return userId;
    }

    public Side side() {
        return side;
    }

    public OrderType type() {
        return type;
    }

    public TimeInForce timeInForce() {
        return timeInForce;
    }

    public long limitPrice() {
        return limitPrice;
    }

    public long quantity() {
        return quantity;
    }

    public int makerFeeBps() {
        return makerFeeBps;
    }

    public int takerFeeBps() {
        return takerFeeBps;
    }

    public String clientOrderId() {
        return clientOrderId;
    }

    public SelfTradePreventionMode selfTradePreventionMode() {
        return selfTradePreventionMode;
    }

    public int trailingDeltaBps() {
        return trailingDeltaBps;
    }

    public boolean isQuoteQuantity() {
        return quoteQuantity;
    }

    public long extremePrice() {
        return extremePrice;
    }

    void amendQuantity(long newQuantity) {
        quantity = newQuantity;
    }

    void ratchet(long price) {
        extremePrice = direction == TriggerDirection.FALL
                ? Math.max(extremePrice, price)
                : Math.min(extremePrice, price);
    }

    public long effectiveStopPrice() {
        long offset = Money.applyBps(extremePrice, trailingDeltaBps);
        return direction == TriggerDirection.FALL ? extremePrice - offset : extremePrice + offset;
    }

    boolean hasTriggered(long price) {
        return direction.isMetBy(price, effectiveStopPrice());
    }

    PendingOrder toPendingOrder() {
        return new PendingOrder(id, userId, side, type, timeInForce, effectiveStopPrice(),
                limitPrice, quantity, makerFeeBps, takerFeeBps, clientOrderId,
                selfTradePreventionMode, trailingDeltaBps, quoteQuantity);
    }
}
