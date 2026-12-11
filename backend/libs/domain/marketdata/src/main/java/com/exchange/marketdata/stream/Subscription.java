package com.exchange.marketdata.stream;

public record Subscription(String channel, String symbol, String interval, String grouping) {

    public Subscription {
        interval = interval == null ? "" : interval;
        grouping = grouping == null ? "" : grouping;
    }

    public static Subscription of(String channel, String symbol) {
        return new Subscription(channel, symbol, "", "");
    }
}
