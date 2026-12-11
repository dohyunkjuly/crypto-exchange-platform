package com.exchange.spot.matching.trigger;

import com.exchange.contracts.spot.v1.OrderType;
import com.exchange.contracts.spot.v1.SelfTradePreventionMode;
import com.exchange.contracts.spot.v1.Side;
import com.exchange.contracts.spot.v1.TimeInForce;
import com.exchange.spot.matching.book.Order;
import java.util.UUID;

public record PendingOrder(
        UUID id,
        long userId,
        Side side,
        OrderType type,
        TimeInForce timeInForce,
        long stopPrice,
        long limitPrice,
        long quantity,
        int makerFeeBps,
        int takerFeeBps,
        String clientOrderId,
        SelfTradePreventionMode selfTradePreventionMode,
        int trailingDeltaBps,
        boolean quoteQuantity) {

    public boolean isTrailing() {
        return trailingDeltaBps > 0;
    }

    public boolean isQuoteQuantity() {
        return quoteQuantity;
    }

    public TriggerDirection direction() {
        return TriggerDirection.of(type, side);
    }

    public Order toActiveOrder() {
        boolean isLimit = type == OrderType.ORDER_TYPE_STOP_LOSS_LIMIT
                || type == OrderType.ORDER_TYPE_TAKE_PROFIT_LIMIT;
        return isLimit
                ? new Order(id, userId, side, OrderType.ORDER_TYPE_LIMIT,
                            timeInForce, limitPrice, quantity, makerFeeBps, takerFeeBps,
                            selfTradePreventionMode)
                : new Order(id, userId, side, OrderType.ORDER_TYPE_MARKET,
                            TimeInForce.TIME_IN_FORCE_IOC, 0, quantity,
                            makerFeeBps, takerFeeBps, selfTradePreventionMode, quoteQuantity);
    }
}
