package com.exchange.marketdata.stream;

import java.util.Set;

public interface MarketFanout {

    void broadcast(Subscription subscription, WsMessage<?> payload);

    Set<Subscription> watched(String channel);
}
