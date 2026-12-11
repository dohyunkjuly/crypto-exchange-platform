package com.exchange.spot.openapi.ws.depth;

import com.exchange.marketdata.stream.WsChannel;
import org.springframework.stereotype.Component;

@Component
public class DepthUpdateChannel implements WsChannel {

    public static final String NAME = "depthUpdate";

    @Override
    public String name() {
        return NAME;
    }
}
