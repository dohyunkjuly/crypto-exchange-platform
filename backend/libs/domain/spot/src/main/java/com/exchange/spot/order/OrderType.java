package com.exchange.spot.order;

import java.util.Arrays;
import java.util.List;

public enum OrderType {
    LIMIT,
    MARKET,
    STOP_LOSS,
    STOP_LOSS_LIMIT,
    TAKE_PROFIT,
    TAKE_PROFIT_LIMIT,
    LIMIT_MAKER;

    public boolean isConditional() {
        return this == STOP_LOSS || this == STOP_LOSS_LIMIT || this == TAKE_PROFIT || this == TAKE_PROFIT_LIMIT;
    }

    public static final List<OrderType> CONDITIONAL = Arrays.stream(values()).filter(OrderType::isConditional).toList();
}
