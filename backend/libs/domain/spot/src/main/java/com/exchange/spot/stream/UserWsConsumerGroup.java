package com.exchange.spot.stream;

import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/** One group per instance: every instance must read the whole topic, or a user misses some updates silently. */
@Component
public class UserWsConsumerGroup {

    private static final Logger log = LoggerFactory.getLogger(UserWsConsumerGroup.class);

    private final String id;

    public UserWsConsumerGroup(@Value("${spring.application.name}") String app) {
        this.id = app + "-user-ws-" + UUID.randomUUID();
        log.info("user WebSocket consumer group for this instance: {}", id);
    }

    public String getId() {
        return id;
    }
}
