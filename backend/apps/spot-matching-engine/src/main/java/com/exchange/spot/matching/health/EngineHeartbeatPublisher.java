package com.exchange.spot.matching.health;

import com.exchange.common.kafka.Topics;
import com.exchange.contracts.spot.v1.EngineHeartbeat;
import com.exchange.spot.matching.kafka.CommandConsumer;
import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class EngineHeartbeatPublisher {

    private static final Logger log = LoggerFactory.getLogger(EngineHeartbeatPublisher.class);

    static final long EVERY_MS = 1_000;

    private final CommandConsumer consumer;
    private final ConsumerLivenessHealthIndicator liveness;
    private final KafkaTemplate<String, byte[]> kafka;
    private final String instance;
    private final AtomicBoolean warned = new AtomicBoolean();

    @Autowired
    public EngineHeartbeatPublisher(CommandConsumer consumer, ConsumerLivenessHealthIndicator liveness,
                                    KafkaTemplate<String, byte[]> kafka) {
        this(consumer, liveness, kafka, hostName());
    }

    EngineHeartbeatPublisher(CommandConsumer consumer, ConsumerLivenessHealthIndicator liveness,
                             KafkaTemplate<String, byte[]> kafka, String instance) {
        this.consumer = consumer;
        this.liveness = liveness;
        this.kafka = kafka;
        this.instance = instance;
    }

    @Scheduled(fixedRate = EVERY_MS)
    public void beat() {
        if (!liveness.isPolling()) {
            return;
        }
        Set<Integer> live = consumer.livePartitions();
        long now = System.currentTimeMillis() * 1_000;
        for (int partition : live) {
            byte[] payload = EngineHeartbeat.newBuilder()
                    .setPartition(partition).setInstance(instance).setSentAtUs(now)
                    .build().toByteArray();
            kafka.send(Topics.SPOT_ENGINE_STATUS, partition, String.valueOf(partition), payload)
                    .whenComplete((result, failure) -> {
                        if (failure == null) {
                            warned.set(false);
                        } else if (warned.compareAndSet(false, true)) {
                            log.warn("heartbeat for partition {} did not reach the broker; the API "
                                    + "pauses its markets until one does", partition, failure);
                        }
                    });
        }
    }

    private static String hostName() {
        try {
            return InetAddress.getLocalHost().getHostName();
        } catch (UnknownHostException e) {
            return "unknown-host";
        }
    }
}
