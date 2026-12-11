package com.exchange.bff.common.config;

import com.exchange.common.kafka.Replication;
import com.exchange.common.kafka.Topics;
import org.apache.kafka.clients.admin.NewTopic;
import org.apache.kafka.common.config.TopicConfig;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;

/** An identical copy lives in spot-settlement, since either app may connect first. Keep the two in step. */
@Configuration
public class SettlementTopicConfig {

    @Bean
    public NewTopic settlementTopic(@Value("${exchange.settlements.partition-count:8}") int partitionCount,
                                 @Value(Replication.FACTOR) int replicationFactor,
            @Value("${exchange.settlements.retention-ms:3600000}") long retentionMs) {
        return TopicBuilder.name(Topics.SPOT_SETTLEMENTS)
                .partitions(partitionCount)
                .replicas(replicationFactor)
                .config(TopicConfig.RETENTION_MS_CONFIG, Long.toString(retentionMs))
                .build();
    }
}
