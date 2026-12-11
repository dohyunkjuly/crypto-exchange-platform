package com.exchange.bff.common.config;

import com.exchange.marketdata.stream.MarketWsHandler;
import com.exchange.marketdata.stream.ProtocolErrors;
import com.exchange.marketdata.stream.SocketLimits;
import com.exchange.marketdata.stream.WsChannel;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class MarketSocketConfig {

    @Bean
    public SocketLimits socketLimits() {
        return new SocketLimits(50, 5_000, 256 * 1024);
    }

    @Bean
    public MarketWsHandler marketWsHandler(ObjectMapper json, ProtocolErrors errors, SocketLimits limits,
                                           List<WsChannel> channels) {
        return new MarketWsHandler(json, errors, limits, channels);
    }
}
