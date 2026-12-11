package com.exchange.marketdata.stream;

import org.springframework.stereotype.Component;

@Component
public class TradeChannel implements WsChannel {

    public static final String NAME = "trade";

    @Override
    public String name() {
        return NAME;
    }
}
