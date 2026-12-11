package com.exchange.spot.symbol;

import com.exchange.common.kafka.Topics;
import com.exchange.contracts.spot.v1.EngineHeartbeat;
import com.google.protobuf.InvalidProtocolBufferException;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.LongSupplier;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

/** Fails closed: a fresh process, or one that cannot reach the broker, pauses every market (docs/reference/trading-gate.md). */
@Component
public class EnginePresence {

    private static final Logger log = LoggerFactory.getLogger(EnginePresence.class);

    static final Duration SILENCE = Duration.ofSeconds(5);

    private final LongSupplier nanoTime;
    private final Map<Integer, Long> lastHeardNanos = new ConcurrentHashMap<>();

    public EnginePresence() {
        this(System::nanoTime);
    }

    EnginePresence(LongSupplier nanoTime) {
        this.nanoTime = nanoTime;
    }

    // The engine declares one partition per command partition: a consumer must not auto-create it with one.
    @KafkaListener(topics = Topics.SPOT_ENGINE_STATUS,
            groupId = "#{@enginePresenceConsumerGroup.id}",
            containerFactory = EnginePresenceConsumerConfig.FACTORY,
            properties = {"auto.offset.reset=latest", "allow.auto.create.topics=false"})
    public void onHeartbeat(ConsumerRecord<String, byte[]> record) {
        EngineHeartbeat beat;
        try {
            beat = EngineHeartbeat.parseFrom(record.value());
        } catch (InvalidProtocolBufferException e) {
            log.warn("unreadable heartbeat on partition {}", record.partition(), e);
            return;
        }
        heard(beat.getPartition());
    }

    void heard(int partition) {
        lastHeardNanos.put(partition, nanoTime.getAsLong());
    }

    public boolean isLive(int partition) {
        Long at = lastHeardNanos.get(partition);
        return at != null && nanoTime.getAsLong() - at < SILENCE.toNanos();
    }
}
