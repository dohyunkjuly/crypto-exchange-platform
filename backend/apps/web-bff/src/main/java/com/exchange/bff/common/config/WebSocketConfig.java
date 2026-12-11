package com.exchange.bff.common.config;

import com.exchange.marketdata.stream.MarketWsHandler;
import com.exchange.bff.userws.UserWsHandler;
import com.exchange.bff.userws.UserWsHandshakeInterceptor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.web.socket.config.annotation.EnableWebSocket;
import org.springframework.web.socket.config.annotation.WebSocketConfigurer;
import org.springframework.web.socket.config.annotation.WebSocketHandlerRegistry;

/** One allowed origin, not {@code "*"}: same-origin policy skips WebSockets, so any page could hold a slot. */
@Configuration
@EnableWebSocket
@EnableScheduling
public class WebSocketConfig implements WebSocketConfigurer {

    private final MarketWsHandler marketSocket;
    private final UserWsHandler userSocket;
    private final UserWsHandshakeInterceptor userHandshake;

    @Value("${exchange.cors.allowed-origin:http://localhost:3000}")
    private String allowedOrigin;

    public WebSocketConfig(MarketWsHandler marketSocket, UserWsHandler userSocket,
                           UserWsHandshakeInterceptor userHandshake) {
        this.userSocket = userSocket;
        this.userHandshake = userHandshake;
        this.marketSocket = marketSocket;
    }

    @Override
    public void registerWebSocketHandlers(WebSocketHandlerRegistry registry) {
        registry.addHandler(marketSocket, "/bff/ws/market").setAllowedOrigins(allowedOrigin);
        registry.addHandler(userSocket, "/bff/ws/user")
                .addInterceptors(userHandshake)
                .setAllowedOrigins(allowedOrigin);
    }
}
