package com.exchange.spot.matching.trigger;

import com.exchange.contracts.spot.v1.OrderType;
import com.exchange.contracts.spot.v1.Side;

public enum TriggerDirection {

    FALL,

    RISE;

    public static TriggerDirection of(OrderType type, Side side) {
        boolean stopLoss = type == OrderType.ORDER_TYPE_STOP_LOSS
                || type == OrderType.ORDER_TYPE_STOP_LOSS_LIMIT;
        if (stopLoss) {
            return side == Side.SIDE_SELL ? FALL : RISE;
        }
        return side == Side.SIDE_SELL ? RISE : FALL;
    }

    public boolean isMetBy(long price, long stopPrice) {
        return this == FALL ? price <= stopPrice : price >= stopPrice;
    }
}
