package com.exchange.spot.matching.config;

import com.exchange.common.kafka.Replication;
import com.exchange.common.kafka.Topics;
import org.apache.kafka.clients.admin.NewTopic;
import org.apache.kafka.common.config.TopicConfig;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;

/**
 * The partition count must equal the command topic's, or a symbol's events lose their order.
 * Never expires: every read model is rebuilt by replaying it.
 */
@Configuration
public class EventTopicConfig {

    @Bean
    public NewTopic eventTopic(@Value("${engine.partition-count}") int partitionCount,
                                 @Value(Replication.FACTOR) int replicationFactor) {
        return TopicBuilder.name(Topics.SPOT_EVENTS)
                .partitions(partitionCount)
                .replicas(replicationFactor)
                .config(TopicConfig.MIN_IN_SYNC_REPLICAS_CONFIG, String.valueOf(Replication.minInSync(replicationFactor)))
                .config(TopicConfig.RETENTION_MS_CONFIG, "-1")
                .build();
    }
}
