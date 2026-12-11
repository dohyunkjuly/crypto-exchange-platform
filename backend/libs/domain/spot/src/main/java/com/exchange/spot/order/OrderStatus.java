package com.exchange.spot.order;

import java.util.List;

public enum OrderStatus {
    PENDING_TRIGGER,
    NEW,
    PARTIALLY_FILLED,
    FILLED,
    CANCELED,
    PENDING_CANCEL,
    REJECTED,
    EXPIRED;

    /** Can still fill, PENDING_CANCEL included until the engine confirms. */
    public static final List<OrderStatus> OPEN = List.of(PENDING_TRIGGER, NEW, PARTIALLY_FILLED, PENDING_CANCEL);

    public static final List<OrderStatus> CANCELABLE = List.of(PENDING_TRIGGER, NEW, PARTIALLY_FILLED);

    public boolean isTerminal() {
        return this == FILLED || this == CANCELED || this == REJECTED || this == EXPIRED;
    }
}
