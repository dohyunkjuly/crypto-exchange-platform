package com.exchange.spot.matching.kafka;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.exchange.common.kafka.Topics;
import com.exchange.contracts.spot.v1.*;
import com.exchange.spot.matching.engine.MatchingEngine;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.apache.kafka.clients.consumer.*;
import org.apache.kafka.clients.producer.*;
import org.apache.kafka.common.serialization.*;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.SpringApplication;
import org.springframework.context.ConfigurableApplicationContext;

class SnapshotIntervalIT {

    private static final String BOOTSTRAP = "localhost:9092";
    private static final long PRICE = 6_325_000_000_000L;

    @BeforeAll
    static void requireInfrastructure() {
        requirePort("kafka", 9092);
        requirePort("minio", 9000);
        EngineTestGuards.abortIfEngineAppIsRunning();
    }

    private static void requirePort(String service, int port) {
        try (Socket socket = new Socket()) {
            socket.connect(new InetSocketAddress("localhost", port), 500);
        } catch (Exception e) {
            Assumptions.abort(service + " not reachable -- run `docker compose up -d`");
        }
    }

    @Test
    @DisplayName("a quiet partition still snapshots on the time interval alone")
    void time_alone_triggers_a_snapshot() throws Exception {
        String symbol = "QUIET" + System.nanoTime();
        String group = "snapshot-interval-it-" + UUID.randomUUID();

        try (ConfigurableApplicationContext engine =
                     startEngine(group, 1_000_000, 1_500)) {

            send(symbol, place(symbol, 1, Side.SIDE_SELL, PRICE, 100_000_000L));
            assertEqualsAtLeastOne(EngineTestGuards.awaitEvents(symbol, 1, Duration.ofSeconds(30)));

            Thread.sleep(2_000);
            RecordMetadata afterTheInterval = send(symbol, place(symbol, 2, Side.SIDE_SELL, PRICE, 100_000_000L));
            assertEqualsAtLeastOne(EngineTestGuards.awaitEvents(symbol, 2, Duration.ofSeconds(30)));

            assertTrue(EngineTestGuards.awaitSnapshotCovering(afterTheInterval, Duration.ofSeconds(30)),
                    "a snapshot pointer should have appeared from the time trigger alone -- "
                            + "snapshot-every=1000000 made the count path unreachable with "
                            + "only two commands");
        }
    }

    private static void assertEqualsAtLeastOne(List<Event> events) {
        assertTrue(!events.isEmpty(), "expected at least one event to be published");
    }

    private static ConfigurableApplicationContext startEngine(
            String group, int snapshotEvery, long snapshotMaxIntervalMs) {
        return new SpringApplication(com.exchange.spot.matching.MatchingEngineApplication.class)
                .run("--spring.main.web-application-type=none",
                     "--spring.kafka.consumer.group-id=" + group,
                     "--spring.kafka.bootstrap-servers=" + BOOTSTRAP,
                     "--engine.snapshot-every=" + snapshotEvery,
                     "--engine.snapshot-max-interval-ms=" + snapshotMaxIntervalMs);
    }

    private static RecordMetadata send(String symbol, byte[] payload) throws Exception {
        try (KafkaProducer<String, byte[]> producer = new KafkaProducer<>(Map.of(
                ProducerConfig.BOOTSTRAP_SERVERS_CONFIG, BOOTSTRAP,
                ProducerConfig.KEY_SERIALIZER_CLASS_CONFIG, StringSerializer.class,
                ProducerConfig.VALUE_SERIALIZER_CLASS_CONFIG, ByteArraySerializer.class))) {
            return producer.send(new ProducerRecord<>(Topics.SPOT_COMMANDS, symbol, payload)).get();
        }
    }

    private static byte[] place(String symbol, long userId, Side side, long price, long qty) {
        return Command.newBuilder()
                .setCommandId(MatchingEngine.toBytes(UUID.randomUUID()))
                .setSymbol(symbol)
                .setTimestampUs(System.currentTimeMillis() * 1_000)
                .setPlaceOrder(PlaceOrder.newBuilder()
                        .setOrderId(MatchingEngine.toBytes(UUID.randomUUID()))
                        .setUserId(userId).setSide(side)
                        .setOrderType(OrderType.ORDER_TYPE_LIMIT)
                        .setTimeInForce(TimeInForce.TIME_IN_FORCE_GTC)
                        .setPrice(price).setQuantity(qty)
                        .setMakerFeeBps(-2).setTakerFeeBps(7))
                .build().toByteArray();
    }
}
