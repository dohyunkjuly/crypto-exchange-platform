package com.exchange.bff.market;

import static org.assertj.core.api.Assertions.assertThat;

import com.exchange.bff.ticker.TickerCache;
import com.fasterxml.jackson.databind.JsonNode;
import java.math.BigDecimal;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {"API_KEY_ENCRYPTION_KEY=AAECAwQFBgcICQoLDA0ODxAREhMUFRYXGBkaGxwdHh8=",
                "MFA_ENCRYPTION_KEY=Hx4dHBsaGRgXFhUUExIREA8ODQwLCgkIBwYFBAMCAQA=",
                "exchange.rate-limit.max-requests=100000"})
class MarketListIT {

    @BeforeAll
    static void requireInfrastructure() {
        requirePort("mysql", 3308);
        requirePort("redis", 6379);
        requirePort("mongodb", 27018);
    }

    @Autowired
    private TestRestTemplate http;

    @Autowired
    private TickerCache cache;

    @BeforeEach
    void ensureTheSnapshotIsBuilt() {
        cache.refresh();
    }

    @Test
    @DisplayName("every seeded market is listed with its assets resolved to codes")
    void symbolsCarryTheOrderFormsRules() {
        JsonNode btc = symbolNamed("BTCUSDT");

        assertThat(btc.get("baseAsset").asText()).isEqualTo("BTC");
        assertThat(btc.get("quoteAsset").asText()).isEqualTo("USDT");
        assertThat(btc.get("status").asText()).isEqualTo("TRADING");

        assertThat(btc.get("priceTick").asText()).isEqualTo("0.01");
        assertThat(btc.get("qtyStep").asText()).isEqualTo("0.00001");
        assertThat(btc.get("minNotional").asText()).isEqualTo("10");

        assertThat(btc.get("marketOrdersEnabled").asBoolean()).isTrue();
    }

    @Test
    void symbolsCarryTheOrderBookGroupingOptions() {
        JsonNode btc = symbolNamed("BTCUSDT");
        JsonNode doge = symbolNamed("DOGEUSDT");

        assertThat(namesOfField(btc.get("depthGroupings")))
                .containsExactly("0.01", "0.1", "1", "10", "50", "100");
        assertThat(namesOfField(doge.get("depthGroupings")))
                .containsExactly("0.00001", "0.0001", "0.001", "0.01");
    }

    @Test
    void everyGroupingIsAWholeMultipleOfThatMarketsTick() {
        for (JsonNode market : get("/bff/symbols")) {
            BigDecimal tick = new BigDecimal(market.get("priceTick").asText());
            for (JsonNode grouping : market.get("depthGroupings")) {
                BigDecimal value = new BigDecimal(grouping.asText());
                assertThat(value).as("%s grouping %s", market.get("symbol").asText(), value)
                        .isGreaterThanOrEqualTo(tick);
                assertThat(value.remainder(tick))
                        .as("%s grouping %s is not a multiple of tick %s",
                                market.get("symbol").asText(), value, tick)
                        .isEqualByComparingTo(BigDecimal.ZERO);
            }
        }
    }

    @Test
    void symbolLimitsAreStringsNotNumbers() {
        JsonNode btc = symbolNamed("BTCUSDT");

        assertThat(btc.get("priceTick").isTextual()).isTrue();
        assertThat(btc.get("qtyStep").isTextual()).isTrue();
        assertThat(btc.get("minNotional").isTextual()).isTrue();
    }

    @Test
    void tickersCarryNoReferenceData() {
        JsonNode ticker = get("/bff/market/tickers").get(0);

        assertThat(ticker.has("priceTick")).isFalse();
        assertThat(ticker.has("minNotional")).isFalse();
        assertThat(ticker.has("lastPrice")).isTrue();
        assertThat(ticker.has("priceChangePercent")).isTrue();
        assertThat(ticker.has("quoteVolume")).isTrue();
    }

    @Test
    void everyVisibleMarketHasATickerEvenWithNoHistory() {
        List<String> listed = namesOf(get("/bff/symbols"));
        List<String> quoted = namesOf(get("/bff/market/tickers"));

        assertThat(listed).contains("BTCUSDT").hasSizeGreaterThan(1);
        assertThat(quoted).containsExactlyInAnyOrderElementsOf(listed);
    }

    @Test
    void repeatedReadsServeTheSameComputedSnapshot() {
        assertThat(cache.all()).isSameAs(cache.all());
    }

    private JsonNode get(String path) {
        return http.getForObject(path, JsonNode.class).get("data");
    }

    private JsonNode symbolNamed(String symbol) {
        for (JsonNode node : get("/bff/symbols")) {
            if (symbol.equals(node.get("symbol").asText())) {
                return node;
            }
        }
        throw new AssertionError(symbol + " is not listed -- reference data missing?");
    }

    private static List<String> namesOfField(JsonNode array) {
        List<String> values = new ArrayList<>();
        array.forEach(node -> values.add(node.asText()));
        return values;
    }

    private static List<String> namesOf(JsonNode array) {
        List<String> names = new ArrayList<>();
        array.forEach(node -> names.add(node.get("symbol").asText()));
        return names;
    }

    private static void requirePort(String service, int port) {
        try (Socket socket = new Socket()) {
            socket.connect(new InetSocketAddress("localhost", port), 500);
        } catch (Exception e) {
            Assumptions.abort(service + " not reachable -- run `docker compose up -d`");
        }
    }
}
