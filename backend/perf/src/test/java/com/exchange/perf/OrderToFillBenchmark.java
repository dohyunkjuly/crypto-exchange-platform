package com.exchange.perf;

import static com.exchange.perf.Stack.*;

import com.exchange.perf.report.Report;
import com.exchange.perf.report.Sections;
import com.fasterxml.jackson.databind.JsonNode;
import java.net.http.HttpResponse;
import java.net.http.WebSocket;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("performance")
class OrderToFillBenchmark {

    private static final int FILLS = 1_000;

    @BeforeAll
    static void requireInfrastructure() throws Exception {
        requireStack();
    }

    @Test
    void click_to_fill() throws Exception {
        List<Account> all = accounts(11, "perf-fill", "10000000");
        List<Account> makers = all.subList(0, 10);
        Account taker = all.get(10);
        String takerCookie = login(taker);
        String price = price(lastPrice());

        placeMany(makers, "SELL", price, "0.001", FILLS + FILLS / 10);
        Thread.sleep(2_000);

        Map<String, Long> sentAt = new ConcurrentHashMap<>();
        List<Long> latencies = new ArrayList<>();
        CountDownLatch filled = new CountDownLatch(FILLS);
        WebSocket ws = socket(wsUrl(BFF) + "/bff/ws/user", takerCookie, frame -> {
            try {
                JsonNode f = JSON.readTree(frame);
                if (!"orderUpdate".equals(f.path("type").asText())) return;
                JsonNode d = f.get("data");
                Long t0 = sentAt.get(d.path("orderId").asText());
                if (t0 != null && "FILLED".equals(d.path("status").asText())) {
                    synchronized (latencies) { latencies.add(System.nanoTime() - t0); }
                    filled.countDown();
                }
            } catch (Exception ignored) {
            }
        });
        ws.request(1);

        for (int i = 0; i < FILLS; i++) {
            long t0 = System.nanoTime();
            HttpResponse<String> r = send(json("POST", BFF + "/bff/orders", limit("BUY", price, "0.001"), takerCookie));
            String orderId = JSON.readTree(r.body()).get("data").get("orderId").asText();
            sentAt.put(orderId, t0);
            Thread.sleep(5);
        }
        filled.await(120, TimeUnit.SECONDS);
        if (latencies.size() < FILLS * 95 / 100) {
            throw new IllegalStateException("only " + latencies.size() + " of " + FILLS + " fills arrived");
        }
        ws.sendClose(WebSocket.NORMAL_CLOSURE, "done");
        for (Account m : makers) send(signed(m, "DELETE", "/v1/orders/open", null));
        send(json("DELETE", BFF + "/bff/orders?symbol=" + SYMBOL, null, takerCookie));
        Report.latency(Sections.HEADLINE, Sections.ORDER_TO_FILL, latencies,
                "1,000 limit buys through web-bff, each filling a resting sell; time until the private socket says FILLED",
                "The whole path a click takes: HTTP, outbox, Kafka, the engine, Kafka, the socket.");
    }
}
