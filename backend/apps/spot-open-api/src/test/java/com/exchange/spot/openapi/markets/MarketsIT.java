package com.exchange.spot.openapi.markets;

import static org.assertj.core.api.Assertions.assertThat;

import com.exchange.marketdata.candle.Market;
import com.exchange.marketdata.depth.DepthBook;
import com.exchange.spot.symbol.SpotSymbol;
import com.exchange.spot.symbol.SpotSymbolRepository;
import com.exchange.spot.symbol.SymbolCatalog;
import com.exchange.spot.symbol.SymbolStatus;
import com.exchange.wallet.asset.Asset;
import com.exchange.wallet.asset.AssetRepository;
import com.exchange.wallet.asset.AssetType;
import com.fasterxml.jackson.databind.JsonNode;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.util.List;
import org.bson.Document;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {"API_KEY_ENCRYPTION_KEY=AAECAwQFBgcICQoLDA0ODxAREhMUFRYXGBkaGxwdHh8=",
                "MFA_ENCRYPTION_KEY=Hx4dHBsaGRgXFhUUExIREA8ODQwLCgkIBwYFBAMCAQA="})
class MarketsIT {

    @BeforeAll
    static void requireInfrastructure() {
        requirePort("mysql", 3308);
        requirePort("mongo", 27018);
        requirePort("redis", 6379);
        requirePort("kafka", 9092);
    }

    @LocalServerPort private int port;
    @Autowired private TestRestTemplate rest;

    @Autowired private AssetRepository assets;
    @Autowired private SpotSymbolRepository markets;
    @Autowired private SymbolCatalog catalog;
    @Autowired private MongoTemplate mongo;
    @Autowired private JdbcTemplate jdbc;

    private JsonNode get(String path) {
        ResponseEntity<JsonNode> r = rest.getForEntity("http://localhost:" + port + path, JsonNode.class);
        return r.getBody();
    }

    @Test
    @DisplayName("a mistyped symbol is refused with 20001 rather than answered with an empty book")
    void errorsCarryThisAppsCodes() {
        assertThat(get("/v1/markets/NOPEUSDT/depth").get("code").asInt()).isEqualTo(20001);
        assertThat(get("/v1/markets/BTCUSDT/candles?interval=7m").get("code").asInt()).isEqualTo(30001);
        assertThat(get("/v1/markets/BTCUSDT/depth?grouping=-1").get("code").asInt()).isEqualTo(30003);
    }

    @Test
    @DisplayName("the book ticker is the best bid and ask of the stored book; a market with no book answers nulls")
    void bookTicker() {
        String suffix = Long.toString(System.nanoTime() % 1_000_000L);
        String symbol = "BT" + suffix + "USDT";
        Long base = assets.save(new Asset("BT" + suffix, "book ticker test base", AssetType.CRYPTO, 8)).getId();
        SpotSymbol made = new SpotSymbol(symbol, base, assets.findBySymbol("USDT").orElseThrow().getId(),
                1_000_000L, 1_000L, 1_000L, 900_000_000_000L, 1_000_000_000L, 0);
        made.setStatus(SymbolStatus.TRADING);
        Long marketId = markets.save(made).getId();
        String bookId = DepthBook.idOf(Market.SPOT, symbol);
        try {
            catalog.refresh();
            JsonNode none = get("/v1/markets/" + symbol + "/book-ticker").get("data");
            assertThat(none.get("symbol").asText()).isEqualTo(symbol);
            assertThat(none.get("bidPrice").isNull()).isTrue();
            assertThat(none.get("askQuantity").isNull()).isTrue();

            mongo.getCollection(Market.SPOT.depthCollection()).insertOne(new Document("_id", bookId)
                    .append("market", Market.SPOT.name()).append("symbol", symbol)
                    .append("bids", new Document().append("10125000000", 200_000_000L).append("10000000000", 400_000_000L))
                    .append("asks", new Document().append("10300000000", 50_000_000L).append("10500000000", 400_000_000L))
                    .append("topBids", List.of(level(10_125_000_000L, 200_000_000L), level(10_000_000_000L, 400_000_000L)))
                    .append("topAsks", List.of(level(10_300_000_000L, 50_000_000L), level(10_500_000_000L, 400_000_000L)))
                    .append("lastSequence", 42L).append("updatedAt", java.util.Date.from(java.time.Instant.now())));

            JsonNode data = get("/v1/markets/" + symbol + "/book-ticker").get("data");
            assertThat(data.get("lastSequence").asLong()).isEqualTo(42L);
            assertThat(data.get("bidPrice").asText()).isEqualTo("101.25");
            assertThat(data.get("bidQuantity").asText()).isEqualTo("2");
            assertThat(data.get("askPrice").asText()).isEqualTo("103");
            assertThat(data.get("askQuantity").asText()).isEqualTo("0.5");

            assertThat(get("/v1/markets/NOPEUSDT/book-ticker").get("code").asInt()).isEqualTo(20001);
        } finally {
            mongo.remove(new Query(Criteria.where("_id").is(bookId)), Market.SPOT.depthCollection());
            jdbc.update("DELETE FROM spot_symbols WHERE id = ?", marketId);
            jdbc.update("DELETE FROM wallet_assets WHERE id = ?", base);
            catalog.refresh();
        }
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
