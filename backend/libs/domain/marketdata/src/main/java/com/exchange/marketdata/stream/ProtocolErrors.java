package com.exchange.marketdata.stream;

public interface ProtocolErrors {

    WsMessage<Void> malformed();

    WsMessage<Void> symbolRequired(Long id);

    WsMessage<Void> unknownAction(Long id, String action);

    WsMessage<Void> tooManySubscriptions(Long id);

    WsMessage<Void> unknownChannel(Long id, String channel);

    WsMessage<Void> render(Long id, Throwable failure);
}
