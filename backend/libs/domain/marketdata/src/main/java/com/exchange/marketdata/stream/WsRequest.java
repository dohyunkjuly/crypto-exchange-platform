package com.exchange.marketdata.stream;

import java.util.Locale;

public record WsRequest(Long id, String action, String channel, String symbol,
                        String interval, String grouping,
                        String apiKey, String timestamp, String signature) {

    private static final String DEFAULT_CHANNEL = "trade";

    public WsRequest {
        action = action == null ? "" : action.trim();
        channel = channel == null || channel.isBlank()
                ? DEFAULT_CHANNEL
                : channel.trim().toLowerCase(Locale.ROOT);
        symbol = symbol == null ? "" : symbol.trim().toUpperCase(Locale.ROOT);
        interval = interval == null ? "" : interval.trim().toLowerCase(Locale.ROOT);
        grouping = grouping == null ? "" : grouping.trim();
        apiKey = apiKey == null ? "" : apiKey.trim();
        timestamp = timestamp == null ? "" : timestamp.trim();
        signature = signature == null ? "" : signature.trim();
    }
}
