package com.exchange.spot.matching.kafka;

import com.exchange.common.kafka.Topics;
import com.exchange.contracts.spot.v1.Event;
import com.exchange.contracts.spot.v1.SnapshotPointer;
import com.exchange.spot.matching.snapshot.SnapshotStore;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.clients.producer.RecordMetadata;
import org.apache.kafka.common.TopicPartition;
import org.apache.kafka.common.serialization.ByteArrayDeserializer;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.junit.jupiter.api.Assumptions;
import org.springframework.context.ConfigurableApplicationContext;

final class EngineTestGuards {

    private static final int ENGINE_HEALTH_PORT = 8090;

    private static Map<TopicPartition, Long> eventsStart;

    private EngineTestGuards() {
    }

    private static synchronized void rememberWhereEventsEnd() {
        if (eventsStart != null) {
            return;
        }
        try (KafkaConsumer<String, byte[]> consumer = reader()) {
            List<TopicPartition> partitions = consumer.partitionsFor(Topics.SPOT_EVENTS).stream()
                    .map(info -> new TopicPartition(info.topic(), info.partition()))
                    .toList();
            eventsStart = consumer.endOffsets(partitions);
        }
    }

    static List<Event> awaitEvents(String symbol, int expected, Duration timeout) throws Exception {
        List<Event> found = new ArrayList<>();
        try (KafkaConsumer<String, byte[]> consumer = reader()) {
            consumer.assign(eventsStart.keySet());
            eventsStart.forEach(consumer::seek);
            long deadline = System.currentTimeMillis() + timeout.toMillis();
            while (System.currentTimeMillis() < deadline && found.size() < expected) {
                for (ConsumerRecord<String, byte[]> record : consumer.poll(Duration.ofMillis(500))) {
                    Event event = Event.parseFrom(record.value());
                    if (event.getSymbol().equals(symbol)) {
                        found.add(event);
                    }
                }
            }
        }
        return found;
    }

    private static KafkaConsumer<String, byte[]> reader() {
        return new KafkaConsumer<>(Map.of(
                ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, "localhost:9092",
                ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class,
                ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG, ByteArrayDeserializer.class));
    }

    static void abortIfEngineAppIsRunning() {
        try (Socket socket = new Socket()) {
            socket.connect(new InetSocketAddress("localhost", ENGINE_HEALTH_PORT), 300);
        } catch (Exception notListening) {
            rememberWhereEventsEnd();
            return;
        }
        Assumptions.abort("the matching engine is running and would process this test's commands "
                + "too -- run `docker compose stop spot-matching-engine` first");
    }

    static void awaitLive(ConfigurableApplicationContext engine, int partition) throws InterruptedException {
        CommandConsumer consumer = engine.getBean(CommandConsumer.class);
        long deadline = System.currentTimeMillis() + 60_000;
        while (!consumer.livePartitions().contains(partition)) {
            if (System.currentTimeMillis() > deadline) {
                throw new AssertionError("partition " + partition + " did not finish replaying");
            }
            Thread.sleep(100);
        }
    }

    static boolean awaitSnapshotCovering(RecordMetadata command, Duration timeout) throws Exception {
        TopicPartition pointers = new TopicPartition(SnapshotStore.TOPIC, command.partition());
        try (KafkaConsumer<String, byte[]> consumer = reader()) {
            consumer.assign(List.of(pointers));
            consumer.seekToBeginning(List.of(pointers));
            long deadline = System.currentTimeMillis() + timeout.toMillis();
            while (System.currentTimeMillis() < deadline) {
                for (ConsumerRecord<String, byte[]> record : consumer.poll(Duration.ofMillis(500))) {
                    if (SnapshotPointer.parseFrom(record.value()).getOffset() >= command.offset()) {
                        return true;
                    }
                }
            }
        }
        return false;
    }
}
