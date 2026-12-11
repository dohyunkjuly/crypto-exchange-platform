package com.exchange.spot.matching.book;

import com.exchange.contracts.spot.v1.OrderType;
import com.exchange.contracts.spot.v1.SelfTradePreventionMode;
import com.exchange.contracts.spot.v1.Side;
import com.exchange.contracts.spot.v1.TimeInForce;
import java.util.UUID;

public final class Order {

    private final UUID id;
    private final long userId;
    private final Side side;
    private final OrderType type;
    private final TimeInForce timeInForce;

    private final long price;

    private long quantity;
    private long remaining;

    private final int makerFeeBps;
    private final int takerFeeBps;

    private final SelfTradePreventionMode selfTradePreventionMode;

    private final boolean quoteQuantity;

    public Order(UUID id, long userId, Side side, OrderType type, TimeInForce timeInForce,
                 long price, long quantity) {
        this(id, userId, side, type, timeInForce, price, quantity, 0, 0);
    }

    public Order(UUID id, long userId, Side side, OrderType type, TimeInForce timeInForce,
                 long price, long quantity, int makerFeeBps, int takerFeeBps) {
        this(id, userId, side, type, timeInForce, price, quantity, makerFeeBps, takerFeeBps,
                SelfTradePreventionMode.SELF_TRADE_PREVENTION_MODE_UNSPECIFIED);
    }

    public Order(UUID id, long userId, Side side, OrderType type, TimeInForce timeInForce,
                 long price, long quantity, int makerFeeBps, int takerFeeBps,
                 SelfTradePreventionMode selfTradePreventionMode) {
        this(id, userId, side, type, timeInForce, price, quantity, makerFeeBps, takerFeeBps,
                selfTradePreventionMode, false);
    }

    public Order(UUID id, long userId, Side side, OrderType type, TimeInForce timeInForce,
                 long price, long quantity, int makerFeeBps, int takerFeeBps,
                 SelfTradePreventionMode selfTradePreventionMode, boolean quoteQuantity) {
        if (quantity <= 0) {
            throw new IllegalArgumentException("quantity must be positive");
        }
        if (type == OrderType.ORDER_TYPE_LIMIT && price <= 0) {
            throw new IllegalArgumentException("a limit order needs a price");
        }
        this.id = id;
        this.userId = userId;
        this.side = side;
        this.type = type;
        this.timeInForce = type == OrderType.ORDER_TYPE_MARKET
                ? TimeInForce.TIME_IN_FORCE_IOC
                : timeInForce;
        this.price = price;
        this.quantity = quantity;
        this.remaining = quantity;
        this.makerFeeBps = makerFeeBps;
        this.takerFeeBps = takerFeeBps;
        this.selfTradePreventionMode =
                selfTradePreventionMode == null
                        || selfTradePreventionMode
                                == SelfTradePreventionMode.SELF_TRADE_PREVENTION_MODE_UNSPECIFIED
                        ? SelfTradePreventionMode.SELF_TRADE_PREVENTION_MODE_EXPIRE_MAKER
                        : selfTradePreventionMode;
        this.quoteQuantity = quoteQuantity;
    }

    public static Order restored(UUID id, long userId, Side side, OrderType type,
                                 TimeInForce timeInForce, long price, long quantity,
                                 long remaining, int makerFeeBps, int takerFeeBps,
                                 SelfTradePreventionMode selfTradePreventionMode) {
        if (remaining <= 0 || remaining > quantity) {
            throw new IllegalArgumentException(
                    "a resting order has 0 < remaining <= quantity, got " + remaining
                            + " of " + quantity);
        }
        Order order = new Order(id, userId, side, type, timeInForce, price, quantity,
                makerFeeBps, takerFeeBps, selfTradePreventionMode);
        order.remaining = remaining;
        return order;
    }

    public int makerFeeBps() {
        return makerFeeBps;
    }

    public int takerFeeBps() {
        return takerFeeBps;
    }

    public SelfTradePreventionMode selfTradePreventionMode() {
        return selfTradePreventionMode;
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

    public long price() {
        return price;
    }

    public long quantity() {
        return quantity;
    }

    public long remaining() {
        return remaining;
    }

    public long filled() {
        return quantity - remaining;
    }

    public boolean isFilled() {
        return remaining == 0;
    }

    boolean isMarket() {
        return type == OrderType.ORDER_TYPE_MARKET;
    }

    boolean isQuoteQuantity() {
        return quoteQuantity;
    }

    /** Rejects an overfill rather than clamping: a fill beyond the order is quantity created from nothing. */
    void reduce(long amount) {
        if (amount <= 0) {
            throw new IllegalArgumentException("fill must be positive, was " + amount);
        }
        if (amount > remaining) {
            throw new IllegalStateException(
                    "fill of " + amount + " exceeds remaining " + remaining + " on order " + id);
        }
        remaining -= amount;
    }

    void reduceQuantityTo(long newQuantity) {
        if (newQuantity <= filled() || newQuantity > quantity) {
            throw new IllegalArgumentException("new quantity " + newQuantity
                    + " must be above filled " + filled() + " and at most " + quantity);
        }
        remaining -= quantity - newQuantity;
        quantity = newQuantity;
    }

    boolean sameUserAs(Order other) {
        return userId == other.userId;
    }

    @Override
    public String toString() {
        return "Order[" + id + " " + side + " " + quantity + (quoteQuantity ? " quote" : "")
                + "@" + price + " remaining=" + remaining + "]";
    }
}
