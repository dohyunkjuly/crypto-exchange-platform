package com.exchange.spot.order;

import com.exchange.contracts.spot.v1.SelfTradePreventionMode;
import com.exchange.spot.order.exception.OrderExceptions.InvalidOrderTypeException;
import com.exchange.spot.order.exception.OrderExceptions.InvalidSelfTradePreventionModeException;
import com.exchange.spot.order.exception.OrderExceptions.InvalidSideException;
import com.exchange.spot.order.exception.OrderExceptions.InvalidTimeInForceException;
import java.util.Map;

public final class OrderRequestFields {

    private static final Map<String, SelfTradePreventionMode> MODES = Map.of(
            "EXPIRE_TAKER", SelfTradePreventionMode.SELF_TRADE_PREVENTION_MODE_EXPIRE_TAKER,
            "EXPIRE_MAKER", SelfTradePreventionMode.SELF_TRADE_PREVENTION_MODE_EXPIRE_MAKER,
            "EXPIRE_BOTH", SelfTradePreventionMode.SELF_TRADE_PREVENTION_MODE_EXPIRE_BOTH);

    private OrderRequestFields() {
    }

    public static Side side(String value) {
        try {
            return value == null ? null : Side.valueOf(value);
        } catch (IllegalArgumentException e) {
            throw new InvalidSideException(value);
        }
    }

    public static OrderType orderType(String value) {
        try {
            return value == null ? null : OrderType.valueOf(value);
        } catch (IllegalArgumentException e) {
            throw new InvalidOrderTypeException(value);
        }
    }

    public static TimeInForce timeInForce(String value) {
        try {
            return value == null ? null : TimeInForce.valueOf(value);
        } catch (IllegalArgumentException e) {
            throw new InvalidTimeInForceException(value);
        }
    }

    public static SelfTradePreventionMode selfTradePreventionMode(String value) {
        if (value == null) {
            return null;
        }
        SelfTradePreventionMode mode = MODES.get(value);
        if (mode == null) {
            throw new InvalidSelfTradePreventionModeException(value);
        }
        return mode;
    }
}
