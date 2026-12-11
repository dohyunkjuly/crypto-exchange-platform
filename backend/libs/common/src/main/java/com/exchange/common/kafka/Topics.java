package com.exchange.common.kafka;

/** A market's messages share a partition and stay ordered: price-time priority depends on it. */
public final class Topics {

    public static final String SPOT_COMMANDS = "exchange.spot.commands.v1";

    public static final String SPOT_EVENTS = "exchange.spot.events.v1";

    public static final String SPOT_SETTLEMENTS = "exchange.spot.settlements.v1";

    public static final String SPOT_DEPTH = "exchange.spot.depth.v1";

    public static final String SPOT_ENGINE_STATUS = "exchange.spot.engine-status.v1";

    private Topics() {
    }
}
