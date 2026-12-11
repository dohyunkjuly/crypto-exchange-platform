package com.exchange.bff.marketws;

import static org.assertj.core.api.Assertions.assertThat;

import com.exchange.marketdata.candle.Market;
import com.exchange.marketdata.stream.DepthChannel;
import com.exchange.marketdata.stream.KlineChannel;
import com.exchange.marketdata.stream.MarketWsHandler;
import com.exchange.marketdata.stream.Subscription;
import com.exchange.marketdata.stream.TradeChannel;
import com.exchange.marketdata.depth.DepthBook;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.URI;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.ArrayList;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import org.bson.Document;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketHttpHeaders;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.client.standard.StandardWebSocketClient;
import org.springframework.web.socket.handler.TextWebSocketHandler;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {"API_KEY_ENCRYPTION_KEY=AAECAwQFBgcICQoLDA0ODxAREhMUFRYXGBkaGxwdHh8=",
                "MFA_ENCRYPTION_KEY=Hx4dHBsaGRgXFhUUExIREA8ODQwLCgkIBwYFBAMCAQA="})
class DepthWsIT {

    private static final Duration TIMEOUT = Duration.ofSeconds(20);
    private static final long ONE = 100_000_000L;

    @BeforeAll
    static void requireInfrastructure() {
        requirePort("mysql", 3308);
        requirePort("kafka", 9092);
        requirePort("redis", 6379);
        requirePort("mongodb", 27018);
    }

    @LocalServerPort
    private int port;

    @Autowired
    private MongoTemplate mongo;

    @Autowired
    private MarketWsHandler handler;

    private final ObjectMapper json = new ObjectMapper();
    private final List<String> inserted = new ArrayList<>();

    private final List<String> stashed = new ArrayList<>();
    private WebSocketSession session;

    @AfterEach
    void cleanUp() throws Exception {
        if (session != null && session.isOpen()) {
            session.close(CloseStatus.NORMAL);
        }
        for (String id : inserted) {
            mongo.remove(new Query(Criteria.where("_id").is(id)),
                    Market.SPOT.depthCollection());
        }
    }

    @Test
    @DisplayName("subscribing to depth returns the book immediately, before anything changes")
    void subscribingSendsTheCurrentBookAtOnce() throws Exception {
        String symbol = insertBook("WSDEPTH", 11, 2 * ONE);
        BlockingQueue<String> received = new LinkedBlockingQueue<>();

        session = connect(received);
        subscribe(DepthChannel.NAME, symbol, received);

        JsonNode data = awaitMessage(received, "depth").get("data");
        assertThat(data.get("symbol").asText()).isEqualTo(symbol);
        assertThat(data.get("lastSequence").asLong()).isEqualTo(11L);
        assertThat(data.get("bids").get(0).get("price").asText()).isEqualTo("101.25");
        assertThat(data.get("bids").get(0).get("quantity").asText()).isEqualTo("2");
    }

    @Test
    void subscribingToAMarketWithNoBookStillGetsAnEmptyLadder() throws Exception {
        BlockingQueue<String> received = new LinkedBlockingQueue<>();

        session = connect(received);
        subscribe(DepthChannel.NAME, "WSDEPTHNONE" + (System.nanoTime() % 1_000_000), received);

        JsonNode data = awaitMessage(received, "depth").get("data");
        assertThat(data.get("bids")).isEmpty();
        assertThat(data.get("asks")).isEmpty();
        assertThat(data.get("lastSequence").asLong()).isZero();
    }

    @Test
    @DisplayName("a book that moves is pushed again within the publish interval")
    void aChangedBookIsPushedAgain() throws Exception {
        String symbol = insertBook("WSDEPTHMOVE", 11, 2 * ONE);
        BlockingQueue<String> received = new LinkedBlockingQueue<>();

        session = connect(received);
        subscribe(DepthChannel.NAME, symbol, received);
        awaitSubscriber(DepthChannel.NAME, symbol);
        assertThat(awaitMessage(received, "depth").get("data").get("lastSequence").asLong())
                .isEqualTo(11L);

        updateBestBid(symbol, 12, 7 * ONE);

        JsonNode data = awaitFrameAtSequence(received, 12);
        assertThat(data.get("bids").get(0).get("quantity").asText()).isEqualTo("7");
    }

    @Test
    void aGroupedSubscriptionReceivesBucketedLevels() throws Exception {
        String symbol = insertBook("WSDEPTHGROUP", 11, 2 * ONE);
        BlockingQueue<String> received = new LinkedBlockingQueue<>();

        session = connect(received);
        send(Map.of("action", "subscribe", "channel", DepthChannel.NAME,
                "symbol", symbol, "grouping", "1"));
        JsonNode ack = awaitMessage(received, "subscribed").get("data");
        assertThat(ack.get("grouping").asText()).isEqualTo("1");

        JsonNode data = awaitMessage(received, "depth").get("data");
        assertThat(data.get("bids").get(0).get("price").asText()).isEqualTo("101");
        assertThat(data.get("asks").get(0).get("price").asText()).isEqualTo("103");
    }

    @Test
    void twoGroupingsOfOneMarketEachGetTheirOwnFrames() throws Exception {
        String symbol = insertBook("WSDEPTHTWO", 11, 2 * ONE);
        BlockingQueue<String> coarse = new LinkedBlockingQueue<>();

        session = connect(coarse);
        send(Map.of("action", "subscribe", "channel", DepthChannel.NAME,
                "symbol", symbol, "grouping", "1"));
        awaitMessage(coarse, "subscribed");
        send(Map.of("action", "subscribe", "channel", DepthChannel.NAME,
                "symbol", symbol, "grouping", "10"));
        awaitMessage(coarse, "subscribed");

        List<String> bidPrices = new ArrayList<>();
        Instant deadline = Instant.now().plus(Duration.ofSeconds(10));
        while (Instant.now().isBefore(deadline) && bidPrices.size() < 2) {
            JsonNode data = awaitMessage(coarse, "depth").get("data");
            String price = data.get("bids").get(0).get("price").asText();
            if (!bidPrices.contains(price)) {
                bidPrices.add(price);
            }
        }
        assertThat(bidPrices).containsExactlyInAnyOrder("101", "100");
    }

    @Test
    void aGroupingThisMarketDoesNotOfferIsRefused() throws Exception {
        BlockingQueue<String> received = new LinkedBlockingQueue<>();
        session = connect(received);

        send(Map.of("id", 5, "action", "subscribe", "channel", DepthChannel.NAME,
                "symbol", "BTCUSDT", "grouping", "0.037"));

        JsonNode error = awaitMessage(received, "error");
        assertThat(error.get("code").asInt()).isEqualTo(7007);
        assertThat(error.get("id").asInt()).isEqualTo(5);
    }

    @Test
    void aGroupingThisMarketDoesOfferIsAccepted() throws Exception {
        BlockingQueue<String> received = new LinkedBlockingQueue<>();
        session = connect(received);

        send(Map.of("action", "subscribe", "channel", DepthChannel.NAME,
                "symbol", "BTCUSDT", "grouping", "0.1"));

        assertThat(awaitMessage(received, "subscribed").get("data").get("grouping").asText())
                .isEqualTo("0.1");
    }

    @Test
    void aQuietBookIsNotResentEveryTick() throws Exception {
        String symbol = insertBook("WSDEPTHQUIET", 11, 2 * ONE);
        BlockingQueue<String> received = new LinkedBlockingQueue<>();

        session = connect(received);
        subscribe(DepthChannel.NAME, symbol, received);
        awaitSubscriber(DepthChannel.NAME, symbol);

        Thread.sleep(1_000);
        received.clear();

        Thread.sleep(1_500);

        assertThat(typesReceived(received)).doesNotContain("depth");
    }

    @Test
    void aTradeSubscriberIsSentNoDepthFrames() throws Exception {
        String symbol = insertBook("WSDEPTHISOLA", 11, 2 * ONE);
        BlockingQueue<String> received = new LinkedBlockingQueue<>();

        session = connect(received);
        subscribe(TradeChannel.NAME, symbol, received);
        awaitSubscriber(TradeChannel.NAME, symbol);

        updateBestBid(symbol, 12, 7 * ONE);
        Thread.sleep(1_500);

        assertThat(typesReceived(received)).doesNotContain("depth");
    }

    @Test
    void aDepthSubscriberIsNotAlsoSubscribedToTrades() throws Exception {
        String symbol = insertBook("WSDEPTHONLY", 11, 2 * ONE);
        BlockingQueue<String> received = new LinkedBlockingQueue<>();

        session = connect(received);
        subscribe(DepthChannel.NAME, symbol, received);
        awaitSubscriber(DepthChannel.NAME, symbol);

        assertThat(handler.subscriberCount(Subscription.of(TradeChannel.NAME, symbol))).isZero();
    }

    @Test
    void subscribingToTheTickerReturnsTheSummaryAtOnce() throws Exception {
        BlockingQueue<String> received = new LinkedBlockingQueue<>();
        session = connect(received);

        send(Map.of("action", "subscribe", "channel", "ticker", "symbol", "BTCUSDT"));
        assertThat(awaitMessage(received, "subscribed").get("data").get("channel").asText())
                .isEqualTo("ticker");

        JsonNode data = awaitMessage(received, "ticker").get("data");
        assertThat(data.get("symbol").asText()).isEqualTo("BTCUSDT");
        assertThat(data.has("volume")).isTrue();
        assertThat(data.has("highPrice")).isTrue();
        assertThat(data.has("priceChangePercent")).isTrue();
        assertThat(data.get("lastPrice").isTextual()).isTrue();
    }

    @Test
    void aTickerSubscriberIsSentNoDepthFrames() throws Exception {
        String symbol = insertBook("WSTICKERISO", 11, 2 * ONE);
        BlockingQueue<String> received = new LinkedBlockingQueue<>();

        session = connect(received);
        send(Map.of("action", "subscribe", "channel", "ticker", "symbol", symbol));
        awaitMessage(received, "subscribed");

        updateBestBid(symbol, 12, 7 * ONE);
        Thread.sleep(1_500);

        assertThat(typesReceived(received)).doesNotContain("depth");
    }

    @Test
    void anUnknownChannelIsRefused() throws Exception {
        BlockingQueue<String> received = new LinkedBlockingQueue<>();
        session = connect(received);

        send(Map.of("id", 9, "action", "subscribe", "channel", "orderbok",
                "symbol", "BTCUSDT"));

        JsonNode error = awaitMessage(received, "error");
        assertThat(error.get("code").asInt()).isEqualTo(7005);
        assertThat(error.get("id").asInt()).isEqualTo(9);
    }

    private WebSocketSession connect(BlockingQueue<String> sink) throws Exception {
        WebSocketHttpHeaders headers = new WebSocketHttpHeaders();
        headers.setOrigin("http://localhost:3000");
        return new StandardWebSocketClient()
                .execute(new TextWebSocketHandler() {
                    @Override
                    protected void handleTextMessage(WebSocketSession s, TextMessage m) {
                        sink.add(m.getPayload());
                    }
                }, headers, URI.create("ws://localhost:" + port + "/bff/ws/market"))
                .get(10, TimeUnit.SECONDS);
    }

    private void subscribe(String channel, String symbol, BlockingQueue<String> received)
            throws Exception {
        send(Map.of("action", "subscribe", "channel", channel, "symbol", symbol));
        JsonNode data = awaitMessage(received, "subscribed").get("data");
        assertThat(data.get("channel").asText()).isEqualTo(channel);
        assertThat(data.get("symbol").asText()).isEqualTo(symbol);
    }

    private void send(Map<String, Object> request) throws Exception {
        session.sendMessage(new TextMessage(json.writeValueAsString(request)));
    }

    private void awaitSubscriber(String channel, String symbol) throws Exception {
        Instant deadline = Instant.now().plus(TIMEOUT);
        while (Instant.now().isBefore(deadline)) {
            if (handler.subscriberCount(Subscription.of(channel, symbol)) > 0) {
                return;
            }
            Thread.sleep(20);
        }
        throw new AssertionError("server never registered a " + channel + " subscriber for "
                + symbol);
    }

    private JsonNode awaitMessage(BlockingQueue<String> received, String type) throws Exception {
        for (java.util.Iterator<String> it = stashed.iterator(); it.hasNext(); ) {
            String payload = it.next();
            JsonNode node = json.readTree(payload);
            if (type.equals(node.path("type").asText())) {
                it.remove();
                return node;
            }
        }
        Instant deadline = Instant.now().plus(TIMEOUT);
        while (Instant.now().isBefore(deadline)) {
            String payload = received.poll(500, TimeUnit.MILLISECONDS);
            if (payload == null) {
                continue;
            }
            JsonNode node = json.readTree(payload);
            if (type.equals(node.path("type").asText())) {
                return node;
            }
            stashed.add(payload);
        }
        throw new AssertionError("no " + type + " frame arrived within " + TIMEOUT);
    }

    private JsonNode awaitFrameAtSequence(BlockingQueue<String> received, long sequence)
            throws Exception {
        Instant deadline = Instant.now().plus(TIMEOUT);
        while (Instant.now().isBefore(deadline)) {
            JsonNode data = awaitMessage(received, "depth").get("data");
            if (data.get("lastSequence").asLong() == sequence) {
                return data;
            }
        }
        throw new AssertionError("no depth frame at sequence " + sequence);
    }

    private List<String> typesReceived(BlockingQueue<String> received) throws Exception {
        List<String> types = new ArrayList<>();
        for (String payload : stashed) {
            types.add(json.readTree(payload).path("type").asText());
        }
        stashed.clear();
        String payload;
        while ((payload = received.poll()) != null) {
            types.add(json.readTree(payload).path("type").asText());
        }
        return types;
    }

    private String insertBook(String prefix, long lastSequence, long bestBidQuantity) {
        String symbol = prefix + (System.nanoTime() % 1_000_000);
        String id = DepthBook.idOf(Market.SPOT, symbol);
        inserted.add(id);

        mongo.getCollection(Market.SPOT.depthCollection()).insertOne(new Document("_id", id)
                .append("market", Market.SPOT.name())
                .append("symbol", symbol)
                .append("bids", new Document(String.valueOf(101_25000000L), bestBidQuantity))
                .append("asks", new Document(String.valueOf(103_00000000L), 3 * ONE))
                .append("topBids", List.of(level(101_25000000L, bestBidQuantity)))
                .append("topAsks", List.of(level(103_00000000L, 3 * ONE)))
                .append("lastSequence", lastSequence)
                .append("updatedAt", java.util.Date.from(Instant.now())));
        return symbol;
    }

    private void updateBestBid(String symbol, long lastSequence, long quantity) {
        mongo.getCollection(Market.SPOT.depthCollection()).updateOne(
                new Document("_id", DepthBook.idOf(Market.SPOT, symbol)),
                new Document("$set", new Document("lastSequence", lastSequence)
                        .append("bids", new Document(String.valueOf(101_25000000L), quantity))
                        .append("topBids", List.of(level(101_25000000L, quantity)))));
    }

    private static Document level(long price, long quantity) {
        return new Document("price", price).append("quantity", quantity);
    }

    private static void requirePort(String service, int port) {
        try (Socket socket = new Socket()) {
            socket.connect(new InetSocketAddress("localhost", port), 500);
        } catch (Exception e) {
            Assumptions.abort(service + " not reachable -- run `docker compose up -d`");
        }
    }
}
