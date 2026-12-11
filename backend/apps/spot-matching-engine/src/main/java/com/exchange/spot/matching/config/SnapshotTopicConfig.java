package com.exchange.spot.matching.config;

import com.exchange.common.kafka.Replication;
import com.exchange.spot.matching.snapshot.SnapshotStore;
import org.apache.kafka.common.config.TopicConfig;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;
import org.apache.kafka.clients.admin.NewTopic;

@Configuration
public class SnapshotTopicConfig {

    @Bean
    public NewTopic snapshotPointerTopic(@Value("${engine.partition-count}") int partitionCount,
                                 @Value(Replication.FACTOR) int replicationFactor) {
        return TopicBuilder.name(SnapshotStore.TOPIC)
                .partitions(partitionCount)
                .replicas(replicationFactor)
                .config(TopicConfig.MIN_IN_SYNC_REPLICAS_CONFIG, String.valueOf(Replication.minInSync(replicationFactor)))
                .config(TopicConfig.CLEANUP_POLICY_CONFIG, TopicConfig.CLEANUP_POLICY_COMPACT)
                .config(TopicConfig.SEGMENT_BYTES_CONFIG, String.valueOf(32 * 1024 * 1024))
                .build();
    }
}
