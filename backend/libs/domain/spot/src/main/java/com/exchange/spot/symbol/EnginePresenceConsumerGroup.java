package com.exchange.spot.symbol;

import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component("enginePresenceConsumerGroup")
public class EnginePresenceConsumerGroup {

    private final String id;

    public EnginePresenceConsumerGroup(@Value("${spring.application.name}") String app) {
        this.id = app + "-engine-status-" + UUID.randomUUID();
    }

    public String getId() {
        return id;
    }
}
