package com.exchange.spot.stream;

import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

@Component
public class SettlementConsumerGroup {

    private static final Logger log = LoggerFactory.getLogger(SettlementConsumerGroup.class);

    private final String id;

    public SettlementConsumerGroup(@Value("${spring.application.name}") String app) {
        this.id = app + "-settlements-" + UUID.randomUUID();
        log.info("settlement consumer group for this instance: {}", id);
    }

    public String getId() {
        return id;
    }
}
