package com.exchange.marketdata.stream;

public record SocketLimits(int maxSubscriptionsPerConnection, int sendTimeLimitMs, int sendBufferLimitBytes) {
}
