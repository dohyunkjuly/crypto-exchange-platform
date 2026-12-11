package com.exchange.spot.openapi.ws;

import com.exchange.marketdata.stream.ProtocolErrors;
import com.exchange.marketdata.stream.SocketLimits;
import com.exchange.marketdata.stream.WsChannel;
import com.exchange.spot.openapi.common.security.ApiKeyCache;
import com.exchange.spot.openapi.common.security.SignedRequestAuthenticator;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Clock;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class SocketConfig {

    @Bean
    public SocketLimits socketLimits() {
        return new SocketLimits(50, 5_000, 256 * 1024);
    }

    @Bean
    public OpenApiWsHandler openApiWsHandler(ObjectMapper json, ProtocolErrors errors, SocketLimits limits,
                                             List<WsChannel> channels, SignedRequestAuthenticator authenticator,
                                             ApiKeyCache keys, Clock clock,
                                             @Value("${exchange.rate-limit.ws-connections-per-ip}")
                                             int connectionsPerIp) {
        return new OpenApiWsHandler(json, errors, limits, channels, authenticator, keys, clock, connectionsPerIp);
    }
}
