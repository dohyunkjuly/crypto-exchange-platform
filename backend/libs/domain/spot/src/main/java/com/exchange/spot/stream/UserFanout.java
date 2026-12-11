package com.exchange.spot.stream;

import com.exchange.marketdata.stream.WsMessage;

public interface UserFanout {
    void sendTo(Long userId, WsMessage<?> payload);
}
