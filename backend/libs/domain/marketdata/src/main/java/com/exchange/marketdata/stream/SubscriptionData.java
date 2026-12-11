package com.exchange.marketdata.stream;

import com.fasterxml.jackson.annotation.JsonInclude;

@JsonInclude(JsonInclude.Include.NON_EMPTY)
public record SubscriptionData(String channel, String symbol, String interval,
                               String grouping) {
}
