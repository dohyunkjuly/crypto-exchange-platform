package com.exchange.bff.market;

import static org.assertj.core.api.Assertions.assertThat;

import com.exchange.marketdata.candle.Market;
import com.exchange.marketdata.depth.DepthBook;
import com.exchange.marketdata.tape.TradeTape;
import com.fasterxml.jackson.databind.JsonNode;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.util.ArrayList;
import java.util.List;
import org.bson.Document;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {"API_KEY_ENCRYPTION_KEY=AAECAwQFBgcICQoLDA0ODxAREhMUFRYXGBkaGxwdHh8=",
                "MFA_ENCRYPTION_KEY=Hx4dHBsaGRgXFhUUExIREA8ODQwLCgkIBwYFBAMCAQA=",
                "exchange.rate-limit.max-requests=100000"})
class DepthEndpointIT {

    private static final long ONE = 100_000_000L;

    private static final long BID_BEST = 101_25000000L;
    private static final long BID_MID = 100_00000000L;
    private static final long BID_LOW = 99_50000000L;
    private static final long ASK_BEST = 103_00000000L;
    private static final long ASK_MID = 104_75000000L;
    private static final long ASK_HIGH = 105_00000000L;

    @BeforeAll
    static void requireInfrastructure() {
        requirePort("mysql", 3308);
        requirePort("redis", 6379);
        requirePort("mongodb", 27018);
    }

    @Autowired
    private TestRestTemplate http;

    @Autowired
    private MongoTemplate mongo;

    private final List<String> inserted = new ArrayList<>();
    private final List<String> tapesInserted = new ArrayList<>();

    @AfterEach
    void removeTestBooks() {
        for (String id : inserted) {
            mongo.remove(new Query(Criteria.where("_id").is(id)),
                    Market.SPOT.depthCollection());
        }
        for (String id : tapesInserted) {
            mongo.remove(new Query(Criteria.where("_id").is(id)),
                    Market.SPOT.tapeCollection());
        }
    }

    @Test
    void returnsTheTopOfBookAsDecimalStrings() {
        String symbol = insertBook("ITDEPTHREST", 42);

        JsonNode data = get(symbol, "?limit=20");

        assertThat(data.get("symbol").asText()).isEqualTo(symbol);
        assertThat(data.get("lastSequence").asLong()).isEqualTo(42L);

        assertThat(data.get("bids").get(0).get("price").isTextual()).isTrue();
        assertThat(data.get("bids").get(0).get("price").asText()).isEqualTo("101.25");
        assertThat(data.get("bids").get(0).get("quantity").asText()).isEqualTo("2");
        assertThat(data.get("asks").get(0).get("price").asText()).isEqualTo("103");
    }

    @Test
    void ordersBothSidesBestPriceFirst() {
        String symbol = insertBook("ITDEPTHORDER", 7);

        JsonNode data = get(symbol, "?limit=20");

        assertThat(prices(data.get("bids"))).containsExactly("101.25", "100", "99.5");
        assertThat(prices(data.get("asks"))).containsExactly("103", "104.75", "105");
    }

    @Test
    void reachingPastThePrecomputedTopReadsTheSameBook() {
        String symbol = insertBook("ITDEPTHDEEP", 7);

        JsonNode shallow = get(symbol, "?limit=20");
        JsonNode deep = get(symbol, "?limit=" + (DepthBook.TOP_LEVELS + 1));

        assertThat(prices(deep.get("bids"))).isEqualTo(prices(shallow.get("bids")));
        assertThat(prices(deep.get("asks"))).isEqualTo(prices(shallow.get("asks")));
    }

    @Test
    void groupingCollapsesLevelsIntoBuckets() {
        String symbol = insertBook("ITDEPTHGROUP", 7);

        JsonNode data = get(symbol, "?grouping=1");

        assertThat(prices(data.get("bids"))).containsExactly("101", "100", "99");
        assertThat(prices(data.get("asks"))).containsExactly("103", "105");
        assertThat(data.get("asks").get(1).get("quantity").asText()).isEqualTo("7");
    }

    @Test
    void groupingRoundsBidsDownAndAsksUp() {
        String symbol = insertBook("ITDEPTHROUND", 7);

        JsonNode data = get(symbol, "?grouping=10");

        assertThat(prices(data.get("bids"))).containsExactly("100", "90");
        assertThat(prices(data.get("asks"))).containsExactly("110");
    }

    @Test
    void anUnreadableGroupingIsRefused() {
        String symbol = insertBook("ITDEPTHBADGROUP", 7);

        JsonNode body = http.getForObject(
                "/bff/market/" + symbol + "/depth?grouping=abc", JsonNode.class);

        assertThat(body.get("code").asInt()).isEqualTo(6003);
    }

    @Test
    void aSymbolWithNoBookReturnsAnEmptyLadderRatherThanNotFound() {
        JsonNode data = get("ITDEPTHNOBOOK", "");

        assertThat(data.get("bids")).isEmpty();
        assertThat(data.get("asks")).isEmpty();
        assertThat(data.get("lastSequence").asLong()).isZero();
    }

    @Test
    void anAbsurdLimitFallsBackToTheDefaultInsteadOfFailing() {
        String symbol = insertBook("ITDEPTHLIMIT", 7);

        assertThat(get(symbol, "?limit=0").get("bids")).hasSize(3);
        assertThat(get(symbol, "?limit=-5").get("bids")).hasSize(3);
    }

    @Test
    void returnsRecentTradesNewestFirst() {
        String symbol = insertTape("ITTRADES");

        JsonNode data = http.getForObject(
                "/bff/market/" + symbol + "/trades", JsonNode.class).get("data");

        assertThat(data).hasSize(3);
        assertThat(data.get(0).get("sequence").asLong()).isEqualTo(3L);
        assertThat(data.get(0).get("price").asText()).isEqualTo("102");
        assertThat(data.get(0).get("price").isTextual()).isTrue();
        assertThat(data.get(0).get("takerSide").asText()).isEqualTo("SELL");
    }

    @Test
    void tradesCarryNoCounterpartyOrFees() {
        String symbol = insertTape("ITTRADESPRIV");

        String body = http.getForObject(
                "/bff/market/" + symbol + "/trades", String.class);

        assertThat(body)
                .doesNotContain("userId").doesNotContain("UserId")
                .doesNotContain("feeBps").doesNotContain("FeeBps")
                .doesNotContain("maker").doesNotContain("taker" + "UserId");
    }

    @Test
    void aSymbolWithNoTradesReturnsAnEmptyList() {
        JsonNode data = http.getForObject(
                "/bff/market/ITNOTRADES/trades", JsonNode.class).get("data");

        assertThat(data).isEmpty();
    }

    private String insertTape(String prefix) {
        String symbol = prefix + (System.nanoTime() % 1_000_000);
        String id = TradeTape.idOf(Market.SPOT, symbol);
        tapesInserted.add(id);

        mongo.getCollection(Market.SPOT.tapeCollection()).insertOne(new Document("_id", id)
                .append("market", Market.SPOT.name())
                .append("symbol", symbol)
                .append("trades", List.of(
                        tapeTrade(1, 100 * ONE, "BUY"),
                        tapeTrade(2, 101 * ONE, "BUY"),
                        tapeTrade(3, 102 * ONE, "SELL")))
                .append("lastSequence", 3L)
                .append("updatedAt", java.util.Date.from(java.time.Instant.now())));
        return symbol;
    }

    private static Document tapeTrade(long sequence, long price, String takerSide) {
        return new Document("sequence", sequence)
                .append("price", price)
                .append("quantity", ONE)
                .append("quoteQuantity", price)
                .append("takerSide", takerSide)
                .append("executedAt", java.util.Date.from(
                        java.time.Instant.EPOCH.plusSeconds(sequence)));
    }

    private JsonNode get(String symbol, String queryString) {
        JsonNode body = http.getForObject(
                "/bff/market/" + symbol + "/depth" + queryString, JsonNode.class);
        return body.get("data");
    }

    private static List<String> prices(JsonNode levels) {
        List<String> prices = new ArrayList<>();
        levels.forEach(level -> prices.add(level.get("price").asText()));
        return prices;
    }

    private String insertBook(String prefix, long lastSequence) {
        String symbol = prefix + (System.nanoTime() % 1_000_000);
        String id = DepthBook.idOf(Market.SPOT, symbol);
        inserted.add(id);

        Document book = new Document("_id", id)
                .append("market", Market.SPOT.name())
                .append("symbol", symbol)
                .append("bids", new Document()
                        .append(String.valueOf(BID_LOW), 4 * ONE)
                        .append(String.valueOf(BID_BEST), 2 * ONE)
                        .append(String.valueOf(BID_MID), 3 * ONE))
                .append("asks", new Document()
                        .append(String.valueOf(ASK_HIGH), 4 * ONE)
                        .append(String.valueOf(ASK_BEST), 2 * ONE)
                        .append(String.valueOf(ASK_MID), 3 * ONE))
                .append("topBids", List.of(
                        level(BID_BEST, 2 * ONE), level(BID_MID, 3 * ONE),
                        level(BID_LOW, 4 * ONE)))
                .append("topAsks", List.of(
                        level(ASK_BEST, 2 * ONE), level(ASK_MID, 3 * ONE),
                        level(ASK_HIGH, 4 * ONE)))
                .append("lastSequence", lastSequence)
                .append("updatedAt", java.util.Date.from(java.time.Instant.now()));

        mongo.getCollection(Market.SPOT.depthCollection()).insertOne(book);
        return symbol;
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
