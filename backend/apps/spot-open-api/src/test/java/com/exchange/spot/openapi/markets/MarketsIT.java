package com.exchange.spot.openapi.markets;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import java.net.InetSocketAddress;
import java.net.Socket;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.ResponseEntity;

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

    private static void requirePort(String service, int port) {
        try (Socket socket = new Socket()) {
            socket.connect(new InetSocketAddress("localhost", port), 500);
        } catch (Exception e) {
            Assumptions.abort(service + " not reachable -- run `docker compose up -d`");
        }
    }
}
