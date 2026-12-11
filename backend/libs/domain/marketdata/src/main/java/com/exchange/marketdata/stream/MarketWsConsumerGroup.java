package com.exchange.marketdata.stream;

import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

@Component
public class MarketWsConsumerGroup {

    private static final Logger log = LoggerFactory.getLogger(MarketWsConsumerGroup.class);

    private final String id;

    public MarketWsConsumerGroup(@Value("${spring.application.name}") String app) {
        this.id = app + "-ws-" + UUID.randomUUID();
        log.info("market WebSocket consumer group for this instance: {}", id);
    }

    public String getId() {
        return id;
    }
}
