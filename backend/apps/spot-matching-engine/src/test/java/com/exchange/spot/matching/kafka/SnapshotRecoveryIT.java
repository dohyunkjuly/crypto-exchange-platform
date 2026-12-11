package com.exchange.spot.matching.kafka;

import static org.junit.jupiter.api.Assertions.assertEquals;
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

class SnapshotRecoveryIT {

    private static final String BOOTSTRAP = "localhost:9092";
    private static final long ONE = 100_000_000L;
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
    @DisplayName("a restart restores from a snapshot and the rebuilt book still fills")
    void recovery_uses_the_snapshot() throws Exception {
        String symbol = "SNAP" + System.nanoTime();
        String group = "snapshot-it-" + UUID.randomUUID();

        RecordMetadata taken;
        try (ConfigurableApplicationContext first = startEngine(group, 1)) {
            send(symbol, place(symbol, 1, Side.SIDE_SELL, PRICE, 3 * ONE));
            taken = send(symbol, place(symbol, 2, Side.SIDE_BUY, PRICE, ONE));
            assertEquals(2, EngineTestGuards.awaitEvents(symbol, 2, Duration.ofSeconds(30)).size());
            assertTrue(EngineTestGuards.awaitSnapshotCovering(taken, Duration.ofSeconds(30)),
                    "the engine should have written a snapshot");
        }

        try (ConfigurableApplicationContext second = startEngine(group, 1)) {
            EngineTestGuards.awaitLive(second, taken.partition());

            assertEquals(2, EngineTestGuards.awaitEvents(symbol, 3, Duration.ofSeconds(5)).size(),
                    "recovery must not re-publish");

            send(symbol, place(symbol, 3, Side.SIDE_BUY, PRICE, 2 * ONE));
            List<Event> events = EngineTestGuards.awaitEvents(symbol, 3, Duration.ofSeconds(30));

            assertEquals(3, events.size());
            Event trade = events.get(2);
            assertEquals(Event.PayloadCase.TRADE_EXECUTED, trade.getPayloadCase());
            assertEquals(2 * ONE, trade.getTradeExecuted().getQuantity(),
                    "the partially filled remainder survived the snapshot");
        }
    }

    @Test
    @DisplayName("a command re-sent after a restart is skipped: the snapshot carries what was already done")
    void a_repeat_after_a_restart_is_skipped() throws Exception {
        String symbol = "DUPE" + System.nanoTime();
        String group = "dedupe-it-" + UUID.randomUUID();
        byte[] takes = place(symbol, 2, Side.SIDE_BUY, PRICE, ONE);

        RecordMetadata taken;
        try (ConfigurableApplicationContext first = startEngine(group, 1)) {
            send(symbol, place(symbol, 1, Side.SIDE_SELL, PRICE, 3 * ONE));
            taken = send(symbol, takes);
            assertEquals(2, EngineTestGuards.awaitEvents(symbol, 2, Duration.ofSeconds(30)).size());
            assertTrue(EngineTestGuards.awaitSnapshotCovering(taken, Duration.ofSeconds(30)),
                    "the engine should have written a snapshot");
        }

        try (ConfigurableApplicationContext second = startEngine(group, 1)) {
            EngineTestGuards.awaitLive(second, taken.partition());
            send(symbol, takes);
            send(symbol, place(symbol, 3, Side.SIDE_BUY, PRICE, ONE));

            List<Event> events = EngineTestGuards.awaitEvents(symbol, 4, Duration.ofSeconds(10));
            assertEquals(3, events.size(), "the repeat must add no events");
            Event trade = events.get(2);
            assertEquals(Event.PayloadCase.TRADE_EXECUTED, trade.getPayloadCase());
            assertEquals(3, trade.getTradeExecuted().getTakerUserId(),
                    "the one new trade is the fresh order's, not the repeat's");
        }
    }

    private static ConfigurableApplicationContext startEngine(String group, int snapshotEvery) {
        return new SpringApplication(com.exchange.spot.matching.MatchingEngineApplication.class)
                .run("--spring.main.web-application-type=none",
                     "--spring.kafka.consumer.group-id=" + group,
                     "--spring.kafka.bootstrap-servers=" + BOOTSTRAP,
                     "--engine.snapshot-every=" + snapshotEvery);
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
