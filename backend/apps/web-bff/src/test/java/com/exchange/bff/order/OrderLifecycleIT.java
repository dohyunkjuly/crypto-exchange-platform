package com.exchange.bff.order;

import static org.assertj.core.api.Assertions.assertThat;

import com.exchange.bff.testsupport.SeededDataCleaner;
import com.exchange.common.crypto.Totp;
import com.exchange.common.id.Ulid;
import com.exchange.common.kafka.Topics;
import com.exchange.contracts.spot.v1.CancelAllOrders;
import com.exchange.contracts.spot.v1.CancelOrder;
import com.exchange.contracts.spot.v1.CancelScope;
import com.exchange.contracts.spot.v1.Command;
import com.exchange.contracts.spot.v1.OrderType;
import com.exchange.contracts.spot.v1.Side;
import com.exchange.spot.outbox.SpotCommandOutbox;
import com.exchange.spot.outbox.SpotCommandOutboxRepository;
import com.exchange.spot.symbol.SpotSymbol;
import com.exchange.spot.symbol.SpotSymbolRepository;
import com.exchange.spot.symbol.SymbolStatus;
import com.exchange.spot.trade.SpotTrade;
import com.exchange.spot.trade.SpotTradeRepository;
import com.exchange.user.identity.User;
import com.exchange.user.identity.UserRepository;
import com.exchange.user.kyc.KycLevel;
import com.exchange.user.kyc.KycService;
import com.exchange.user.mfa.MfaService;
import com.exchange.wallet.asset.Asset;
import com.exchange.wallet.asset.AssetRepository;
import com.exchange.wallet.asset.AssetType;
import com.exchange.wallet.balance.BalanceService;
import com.exchange.wallet.ledger.ReferenceType;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.ConsumerRecords;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.common.PartitionInfo;
import org.apache.kafka.common.TopicPartition;
import org.apache.kafka.common.serialization.ByteArrayDeserializer;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.util.ReflectionTestUtils;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {"API_KEY_ENCRYPTION_KEY=AAECAwQFBgcICQoLDA0ODxAREhMUFRYXGBkaGxwdHh8=",
                "MFA_ENCRYPTION_KEY=Hx4dHBsaGRgXFhUUExIREA8ODQwLCgkIBwYFBAMCAQA=",
                "exchange.rate-limit.max-requests=100000"})
class OrderLifecycleIT {

    private static final long PRICE = 1_000_000_000_000L;
    private static final String PRICE_DECIMAL = "10000";
    private static final String QUANTITY_DECIMAL = "1";
    private static final long FUNDING = 1_000_000_000_000_000L;

    @BeforeAll
    static void requireInfrastructure() {
        requirePort("mysql", 3308);
        requirePort("kafka", 9092);
        requirePort("redis", 6379);
        requirePort("mongodb", 27018);
    }

    private static void requirePort(String service, int port) {
        try (Socket socket = new Socket()) {
            socket.connect(new InetSocketAddress("localhost", port), 500);
        } catch (Exception e) {
            Assumptions.abort(service + " not reachable -- run `docker compose up -d`");
        }
    }

    @LocalServerPort
    private int port;

    @Autowired
    private TestRestTemplate rest;

    @Autowired
    private AssetRepository assets;

    @Autowired
    private SpotSymbolRepository spotSymbols;

    @Autowired
    private BalanceService balances;

    @Autowired
    private KycService kyc;

    @Autowired
    private UserRepository users;

    @Autowired
    private MfaService mfa;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private SpotTradeRepository spotTrades;

    @Autowired
    private SpotCommandOutboxRepository outboxRows;

    private String symbolCode;
    private SpotSymbol symbol;

    private final List<Long> createdUserIds = new ArrayList<>();

    @BeforeEach
    void seedMarket() {
        String suffix = Long.toString(System.nanoTime() % 10_000_000_000L);
        symbolCode = "OBIT" + suffix;
        long baseAssetId = assets.save(
                new Asset("OBASE" + suffix, "it base", AssetType.CRYPTO, 8)).getId();
        long quoteAssetId = assets.save(
                new Asset("OQUOTE" + suffix, "it quote", AssetType.CRYPTO, 8)).getId();

        SpotSymbol created = new SpotSymbol(symbolCode, baseAssetId, quoteAssetId,
                1L, 1L, 1L, Long.MAX_VALUE / 2, 1L, commandPartitions().size() - 1);
        created.setStatus(SymbolStatus.TRADING);
        symbol = spotSymbols.save(created);
    }

    @AfterEach
    void removeSeededData() {
        SeededDataCleaner cleaner = new SeededDataCleaner(jdbc);
        cleaner.purgeUsers(createdUserIds);
        createdUserIds.clear();
        if (symbol != null) {
            cleaner.purgeMarket(symbol.getId(), symbol.getBaseAssetId(),
                    symbol.getQuoteAssetId());
        }
    }

    @Test
    @DisplayName("place, read back, and cancel -- and the cancel really reaches the engine")
    void placeReadAndCancel() {
        HttpHeaders session = registerAndLogin();
        verifyAccountForTrading(session);
        fundQuoteBalance(session);

        String orderId = place(session, HttpStatus.ACCEPTED);

        List<Map<String, Object>> open = dataList(get(session, "/bff/orders"));
        Map<String, Object> listed = open.stream()
                .filter(o -> orderId.equals(o.get("orderId")))
                .findFirst()
                .orElseThrow(() -> new AssertionError("placed order missing from open orders"));
        assertThat(listed.get("symbol")).isEqualTo(symbolCode);
        assertThat(listed.get("status")).isEqualTo("NEW");
        assertThat(listed.get("side")).isEqualTo("BUY");
        assertThat(listed.get("price")).isEqualTo("10000");
        assertThat(listed.get("quantity")).isEqualTo("1");
        assertThat(listed.get("remainingQuantity")).isEqualTo("1");
        assertThat(listed.get("filledQuantity")).isEqualTo("0");

        Map<String, Object> single = dataMap(get(session, "/bff/orders/" + orderId));
        assertThat(single.get("orderId")).isEqualTo(orderId);
        assertThat(single.get("symbol")).isEqualTo(symbolCode);

        List<Map<String, Object>> history = dataList(get(session, "/bff/orders/history"));
        assertThat(history).anyMatch(o -> orderId.equals(o.get("orderId")));

        List<TopicPartition> partitions = commandPartitions();
        Map<TopicPartition, Long> before = endOffsets(partitions);

        ResponseEntity<Map> canceled = exchange(session, HttpMethod.DELETE,
                "/bff/orders/" + orderId, Map.class);
        assertThat(canceled.getStatusCode()).isEqualTo(HttpStatus.ACCEPTED);
        assertThat(((Map<?, ?>) canceled.getBody().get("data")).get("orderId")).isEqualTo(orderId);

        Command cancel = awaitCancelCommand(partitions, before, orderId);
        assertThat(cancel.getSymbol()).isEqualTo(symbolCode);
        assertThat(Ulid.toUuid(cancel.getCancelOrder().getOrderId().toByteArray()).toString())
                .isEqualTo(orderId);
    }

    @Test
    @DisplayName("a command the request could not publish is sent by the sweeper")
    void theSweeperPublishesAnUnpublishedCommand() {
        HttpHeaders session = registerAndLogin();
        verifyAccountForTrading(session);
        fundQuoteBalance(session);
        String orderId = place(session, HttpStatus.ACCEPTED);
        long userId = userId(session);

        List<TopicPartition> partitions = commandPartitions();
        Map<TopicPartition, Long> before = endOffsets(partitions);

        UUID commandId = Ulid.randomUuid();
        Command cancel = Command.newBuilder()
                .setCommandId(com.google.protobuf.ByteString.copyFrom(Ulid.toBytes(commandId)))
                .setSymbol(symbolCode)
                .setTimestampUs(Instant.now().toEpochMilli() * 1_000)
                .setCancelOrder(CancelOrder.newBuilder()
                        .setOrderId(com.google.protobuf.ByteString.copyFrom(Ulid.toBytes(UUID.fromString(orderId))))
                        .setUserId(userId))
                .build();
        SpotCommandOutbox row = new SpotCommandOutbox(commandId, symbolCode, symbol.getCommandPartition(),
                UUID.fromString(orderId), userId, cancel.toByteArray());
        ReflectionTestUtils.setField(row, "createdAt", Instant.now().minusSeconds(60));
        outboxRows.save(row);

        Command sent = awaitCancelCommand(partitions, before, orderId);
        assertThat(sent.getCommandId()).as("the row's own id, so the engine can dedupe a re-send")
                .isEqualTo(cancel.getCommandId());

        Instant deadline = Instant.now().plusSeconds(10);
        while (Instant.now().isBefore(deadline)
                && outboxRows.findById(commandId).orElseThrow().getPublishedAt() == null) {
            Thread.onSpinWait();
        }
        assertThat(outboxRows.findById(commandId).orElseThrow().getPublishedAt())
                .as("marked, so the next sweep does not send it again").isNotNull();
    }

    @Test
    @DisplayName("a cancel sent the instant the place is answered still reaches Kafka after it")
    void aCancelNeverOvertakesItsPlace() {
        HttpHeaders session = registerAndLogin();
        verifyAccountForTrading(session);
        fundQuoteBalance(session);
        List<TopicPartition> partitions = commandPartitions();

        for (int round = 0; round < 20; round++) {
            Map<TopicPartition, Long> before = endOffsets(partitions);
            String orderId = place(session, HttpStatus.ACCEPTED);
            assertThat(exchange(session, HttpMethod.DELETE, "/bff/orders/" + orderId, Map.class)
                    .getStatusCode()).isEqualTo(HttpStatus.ACCEPTED);

            assertThat(commandsAbout(partitions, before, orderId))
                    .as("round %d, order %s", round, orderId)
                    .containsExactly(Command.PayloadCase.PLACE_ORDER, Command.PayloadCase.CANCEL_ORDER);
        }
    }

    @Test
    @DisplayName("a burst of orders larger than the connection pool is all accepted, none stuck waiting for a second connection")
    void aBurstLargerThanTheConnectionPoolIsAllAccepted() throws Exception {
        HttpHeaders session = registerAndLogin();
        verifyAccountForTrading(session);
        fundQuoteBalance(session);

        int burst = 40;
        ExecutorService callers = Executors.newFixedThreadPool(burst);
        try {
            List<Future<HttpStatusCode>> answers = new ArrayList<>();
            for (int i = 0; i < burst; i++) {
                answers.add(callers.submit(() -> placeRaw(session).getStatusCode()));
            }
            for (Future<HttpStatusCode> answer : answers) {
                assertThat(answer.get(20, TimeUnit.SECONDS)).isEqualTo(HttpStatus.ACCEPTED);
            }
        } finally {
            callers.shutdownNow();
        }
    }

    @Test
    @DisplayName("cancel all queues one CancelAllOrders for the caller, and only the caller")
    void cancelAllReachesTheEngine() {
        HttpHeaders session = registerAndLogin();
        verifyAccountForTrading(session);
        fundQuoteBalance(session);
        place(session, HttpStatus.ACCEPTED);

        List<TopicPartition> partitions = commandPartitions();
        Map<TopicPartition, Long> before = endOffsets(partitions);

        ResponseEntity<Map> canceled = exchange(session, HttpMethod.DELETE, "/bff/orders", Map.class);
        assertThat(canceled.getStatusCode()).isEqualTo(HttpStatus.ACCEPTED);
        assertThat(((Map<?, ?>) canceled.getBody().get("data")).get("count")).isEqualTo(1);

        Command command = awaitCancelAllCommand(partitions, before, userId(session));
        assertThat(command.getSymbol()).isEqualTo(symbolCode);
    }

    @Test
    @DisplayName("a filtered cancel all is still one command, and carries its filters to the engine")
    void filteredCancelAll() {
        HttpHeaders session = registerAndLogin();
        verifyAccountForTrading(session);
        fundQuoteBalance(session);
        place(session, HttpStatus.ACCEPTED);

        assertThat(cancelAllCount(session, "?scope=TRIGGERS")).isZero();
        assertThat(cancelAllCount(session, "?scope=BOOK&side=SELL")).isZero();

        List<TopicPartition> partitions = commandPartitions();
        Map<TopicPartition, Long> before = endOffsets(partitions);
        assertThat(cancelAllCount(session, "?scope=BOOK&side=BUY&symbol=" + symbolCode)).isEqualTo(1);

        CancelAllOrders request = awaitCancelAllCommand(partitions, before, userId(session))
                .getCancelAllOrders();
        assertThat(request.getSide()).isEqualTo(Side.SIDE_BUY);
        assertThat(request.getScope()).isEqualTo(CancelScope.CANCEL_SCOPE_BOOK);
        assertThat(request.getOrderType()).isEqualTo(OrderType.ORDER_TYPE_UNSPECIFIED);
    }

    private int cancelAllCount(HttpHeaders session, String query) {
        ResponseEntity<Map> response = exchange(session, HttpMethod.DELETE, "/bff/orders" + query, Map.class);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.ACCEPTED);
        return (Integer) ((Map<?, ?>) response.getBody().get("data")).get("count");
    }

    @Test
    @DisplayName("order history filters by pair, side and time, and refuses more than 90 days")
    void historyFilters() {
        HttpHeaders session = registerAndLogin();
        verifyAccountForTrading(session);
        fundQuoteBalance(session);
        String orderId = place(session, HttpStatus.ACCEPTED);

        assertThat(dataList(get(session, "/bff/orders/history?side=BUY&symbol=" + symbolCode)))
                .anyMatch(o -> orderId.equals(o.get("orderId")));
        assertThat(dataList(get(session, "/bff/orders/history?timeField=UPDATED_AT")))
                .anyMatch(o -> orderId.equals(o.get("orderId")));
        assertThat(dataList(get(session, "/bff/orders/history?side=SELL")))
                .noneMatch(o -> orderId.equals(o.get("orderId")));
        assertThat(dataList(get(session, "/bff/orders/history?symbol=NOPEUSDT"))).isEmpty();
        Instant before = Instant.now().minus(Duration.ofDays(1));
        assertThat(dataList(get(session, "/bff/orders/history?from=" + before.minus(Duration.ofDays(2))
                + "&to=" + before))).isEmpty();

        Instant now = Instant.now();
        ResponseEntity<Map> tooLong = get(session, "/bff/orders/history?from="
                + now.minus(Duration.ofDays(91)) + "&to=" + now);
        assertThat(tooLong.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(tooLong.getBody().get("code")).isEqualTo(5017);
        assertThat(get(session, "/bff/trades?from=" + now.minus(Duration.ofDays(91)) + "&to=" + now)
                .getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
    }

    @Test
    @DisplayName("another user can neither read nor cancel an order that is not theirs")
    void ordersAreScopedToTheirOwner() {
        HttpHeaders owner = registerAndLogin();
        verifyAccountForTrading(owner);
        fundQuoteBalance(owner);
        String orderId = place(owner, HttpStatus.ACCEPTED);

        HttpHeaders stranger = registerAndLogin();

        ResponseEntity<Map> read = exchange(stranger, HttpMethod.GET,
                "/bff/orders/" + orderId, Map.class);
        assertThat(read.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(read.getBody().get("code")).isEqualTo(5015);

        ResponseEntity<Map> cancel = exchange(stranger, HttpMethod.DELETE,
                "/bff/orders/" + orderId, Map.class);
        assertThat(cancel.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(cancel.getBody().get("code")).isEqualTo(5015);

        List<Map<String, Object>> stillOpen = dataList(get(owner, "/bff/orders"));
        assertThat(stillOpen).anyMatch(o -> orderId.equals(o.get("orderId")));

        assertThat(dataList(get(stranger, "/bff/orders"))).isEmpty();
    }

    @Test
    @DisplayName("an unknown order id is a 404, not a 500")
    void unknownOrderIsNotFound() {
        HttpHeaders session = registerAndLogin();

        ResponseEntity<Map> response = exchange(session, HttpMethod.GET,
                "/bff/orders/" + Ulid.randomUuid(), Map.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(response.getBody().get("code")).isEqualTo(5015);
    }

    @Test
    @DisplayName("a bad enum value gets its field's own code, and FOK with EXPIRE_BOTH is refused")
    void invalidEnumValuesAndFokWithExpireBothAreRefused() {
        HttpHeaders session = registerAndLogin();
        verifyAccountForTrading(session);
        fundQuoteBalance(session);

        assertThat(placeCode(session, Map.of("side", "HOLD"))).isEqualTo(5021);
        assertThat(placeCode(session, Map.of("orderType", "ICEBERG"))).isEqualTo(5022);
        assertThat(placeCode(session, Map.of("timeInForce", "DAY"))).isEqualTo(5023);
        assertThat(placeCode(session,
                Map.of("selfTradePreventionMode", "NONE"))).isEqualTo(5024);
        assertThat(placeCode(session, Map.of("timeInForce", "FOK",
                "selfTradePreventionMode", "EXPIRE_BOTH"))).isEqualTo(5020);
    }

    private Object placeCode(HttpHeaders session, Map<String, String> overrides) {
        Map<String, String> body = new java.util.HashMap<>(Map.of("symbol", symbolCode,
                "side", "BUY",
                "orderType", "LIMIT",
                "timeInForce", "GTC",
                "price", PRICE_DECIMAL,
                "quantity", QUANTITY_DECIMAL));
        body.putAll(overrides);
        ResponseEntity<Map> response = rest.postForEntity(url("/bff/orders"),
                new HttpEntity<>(body, jsonHeaders(session)), Map.class);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        return response.getBody().get("code");
    }

    private static void assumeNothingSettles() {
        try (org.apache.kafka.clients.admin.AdminClient admin = org.apache.kafka.clients.admin.AdminClient.create(
                java.util.Map.<String, Object>of("bootstrap.servers", "localhost:9092"))) {
            var settlement = admin.describeConsumerGroups(java.util.List.of("spot-settlement")).all().get()
                    .get("spot-settlement");
            Assumptions.assumeTrue(settlement == null || settlement.members().isEmpty(),
                    "spot-settlement is running and would apply the first amend at once -- "
                            + "run `docker compose stop spot-settlement spot-matching-engine` to run this test");
        } catch (InterruptedException | java.util.concurrent.ExecutionException e) {
            throw new IllegalStateException("could not ask the broker who is consuming", e);
        }
    }

    @Test
    @DisplayName("amend is queued and marks the order; a second amend is refused; an unverified account cannot amend")
    void amendIsQueuedOnceAndGatedLikePlacing() {
        assumeNothingSettles();
        rest.getRestTemplate().setRequestFactory(new org.springframework.http.client.JdkClientHttpRequestFactory());
        HttpHeaders session = registerAndLogin();
        verifyAccountForTrading(session);
        fundQuoteBalance(session);
        String orderId = place(session, HttpStatus.ACCEPTED);

        ResponseEntity<Map> amended = amend(session, orderId, Map.of("price", "9000"));
        assertThat(amended.getStatusCode()).isEqualTo(HttpStatus.ACCEPTED);
        assertThat(dataMap(get(session, "/bff/orders/" + orderId)).get("amendPending")).isEqualTo(true);

        ResponseEntity<Map> second = amend(session, orderId, Map.of("price", "9500"));
        assertThat(second.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(second.getBody().get("code")).isEqualTo(5026);

        HttpHeaders unverified = registerAndLogin();
        assertThat(amend(unverified, orderId, Map.of("price", "9000")).getStatusCode())
                .isEqualTo(HttpStatus.FORBIDDEN);
    }

    private ResponseEntity<Map> amend(HttpHeaders session, String orderId, Map<String, String> body) {
        return rest.exchange(url("/bff/orders/" + orderId), HttpMethod.PATCH,
                new HttpEntity<>(body, jsonHeaders(session)), Map.class);
    }

    @Test
    @DisplayName("order endpoints require a session")
    void ordersRequireASession() {
        assertThat(rest.getForEntity(url("/bff/orders"), Map.class).getStatusCode())
                .isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    @Test
    @DisplayName("an unverified account cannot trade, and is told to verify")
    void unverifiedAccountCannotTrade() {
        HttpHeaders session = registerAndLogin();
        verifyEmail(session);
        fundQuoteBalance(session);

        ResponseEntity<Map> response = placeRaw(session);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(response.getBody().get("code")).isEqualTo(2007);
        assertThat((String) response.getBody().get("message")).contains("BASIC");
    }

    @Test
    @DisplayName("KYC alone is not enough -- a second factor is also required")
    void kycWithoutMfaCannotTrade() {
        HttpHeaders session = registerAndLogin();
        verifyEmail(session);
        kyc.approve(userId(session), KycLevel.BASIC, null);
        fundQuoteBalance(session);

        ResponseEntity<Map> response = placeRaw(session);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(response.getBody().get("code")).isEqualTo(2008);
    }

    @Test
    @DisplayName("expired KYC stops trading even though the level is still BASIC")
    void expiredKycCannotTrade() {
        HttpHeaders session = registerAndLogin();
        verifyAccountForTrading(session);
        fundQuoteBalance(session);

        kyc.approve(userId(session), KycLevel.BASIC, Instant.now().minusSeconds(60));

        ResponseEntity<Map> response = placeRaw(session);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(response.getBody().get("code")).isEqualTo(2007);
    }

    @Test
    @DisplayName("an account that has not confirmed its email cannot trade")
    void unconfirmedEmailCannotTrade() {
        HttpHeaders session = registerAndLogin();
        kyc.approve(userId(session), KycLevel.BASIC, null);
        fundQuoteBalance(session);

        ResponseEntity<Map> response = placeRaw(session);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(response.getBody().get("code")).isEqualTo(2015);
    }

    @Test
    @DisplayName("creating an API key needs a higher level than trading does")
    void apiKeysNeedIntermediate() {
        HttpHeaders session = registerAndLogin();
        verifyAccountForTrading(session);

        ResponseEntity<Map> response = rest.postForEntity(url("/bff/api-keys"),
                new HttpEntity<>(Map.of("label", "bot", "canRead", true, "canTrade", true,
                        "mfaCode", "000000"), jsonHeaders(session)), Map.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(response.getBody().get("code")).isEqualTo(2007);
        assertThat((String) response.getBody().get("message")).contains("INTERMEDIATE");
    }

    @Test
    @DisplayName("a lapsed account can still read and cancel, only placing is blocked")
    void lapsedAccountCanStillExitPositions() {
        HttpHeaders session = registerAndLogin();
        verifyAccountForTrading(session);
        fundQuoteBalance(session);
        String orderId = place(session, HttpStatus.ACCEPTED);

        kyc.approve(userId(session), KycLevel.BASIC, Instant.now().minusSeconds(60));

        assertThat(placeRaw(session).getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);

        assertThat(dataList(get(session, "/bff/orders")))
                .anyMatch(o -> orderId.equals(o.get("orderId")));

        ResponseEntity<Map> canceled = exchange(session, HttpMethod.DELETE,
                "/bff/orders/" + orderId, Map.class);
        assertThat(canceled.getStatusCode()).isEqualTo(HttpStatus.ACCEPTED);
    }

    @Test
    @DisplayName("my trades show my own side and fee, never the counterparty's")
    void myTradesShowMyOwnSideAndFee() {
        HttpHeaders session = registerAndLogin();
        long me = userId(session);

        SpotTrade trade = new SpotTrade(UUID.randomUUID(), symbol.getId(), PRICE, 100_000_000L,
                UUID.randomUUID(), UUID.randomUUID(), me + 1, me, true, 1L, Instant.now());
        trade.chargeFees(1_111L, symbol.getBaseAssetId(), 2_222L, symbol.getQuoteAssetId());
        spotTrades.save(trade);

        ResponseEntity<String> raw = rest.exchange(url("/bff/trades?symbol=" + symbolCode),
                HttpMethod.GET, new HttpEntity<>(session), String.class);
        assertThat(raw.getStatusCode()).isEqualTo(HttpStatus.OK);

        List<Map<String, Object>> mine = tradesFrom(session);
        assertThat(mine).hasSize(1);
        assertThat(mine.get(0).get("side")).isEqualTo("SELL");
        assertThat(mine.get(0).get("isMaker")).isEqualTo(false);
        assertThat(mine.get(0).get("fee")).isEqualTo("0.00002222");
        assertThat(raw.getBody()).doesNotContain("0.00001111");
    }

    @Test
    @DisplayName("fees expose both rates, the tier they came from, and rebates as negative")
    void feesReportTheUsersOwnRates() {
        HttpHeaders session = registerAndLogin();

        ResponseEntity<Map> response = rest.exchange(url("/bff/fees"),
                HttpMethod.GET, new HttpEntity<>(session), Map.class);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);

        Map<String, Object> fees = (Map<String, Object>) response.getBody().get("data");
        assertThat(fees.get("tierLevel")).isEqualTo(0);
        assertThat(fees.get("custom")).isEqualTo(false);
        assertThat(fees).containsKeys("makerBps", "takerBps", "makerPercent", "takerPercent");

        int takerBps = (int) fees.get("takerBps");
        assertThat(new java.math.BigDecimal((String) fees.get("takerPercent")))
                .isEqualByComparingTo(new java.math.BigDecimal(takerBps).movePointLeft(2));
    }

    @Test
    void feesRequireASessionAndNothingMore() {
        assertThat(rest.getForEntity(url("/bff/fees"), Map.class).getStatusCode())
                .isEqualTo(HttpStatus.UNAUTHORIZED);

        assertThat(rest.exchange(url("/bff/fees"), HttpMethod.GET,
                new HttpEntity<>(registerAndLogin()), Map.class).getStatusCode())
                .isEqualTo(HttpStatus.OK);
    }

    @Test
    @DisplayName("balances carry the row version a client needs to order the live feed")
    void balancesCarryTheirVersion() {
        HttpHeaders session = registerAndLogin();
        long me = userId(session);
        balances.credit(me, symbol.getQuoteAssetId(), FUNDING,
                com.exchange.wallet.ledger.ReferenceType.DEPOSIT, "seed", "v-seed:" + me);

        ResponseEntity<Map> response = rest.exchange(url("/bff/wallet/balances"),
                HttpMethod.GET, new HttpEntity<>(session), Map.class);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);

        List<Map<String, Object>> listed = (List<Map<String, Object>>) response.getBody().get("data");
        assertThat(listed).isNotEmpty();
        assertThat(listed.get(0)).containsKey("version");
        assertThat(((Number) listed.get(0).get("version")).longValue()).isNotNegative();
    }

    @Test
    void myTradesRequireASession() {
        ResponseEntity<Map> anonymous = rest.getForEntity(url("/bff/trades"), Map.class);

        assertThat(anonymous.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    @Test
    void myTradesInAnUntradedMarketAreEmpty() {
        HttpHeaders session = registerAndLogin();

        assertThat(tradesFrom(session)).isEmpty();
    }

    @SuppressWarnings("unchecked")
    private List<Map<String, Object>> tradesFrom(HttpHeaders session) {
        ResponseEntity<Map> response = rest.exchange(url("/bff/trades?symbol=" + symbolCode),
                HttpMethod.GET, new HttpEntity<>(session), Map.class);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        return (List<Map<String, Object>>) response.getBody().get("data");
    }

    private HttpHeaders registerAndLogin() {
        String email = "order-it-" + UUID.randomUUID() + "@example.com";
        String password = "correct-horse-battery";

        ResponseEntity<Map> registered = rest.postForEntity(url("/bff/auth/register"),
                json(Map.of("email", email, "password", password, "name", "IT")), Map.class);
        assertThat(registered.getStatusCode()).isEqualTo(HttpStatus.CREATED);

        ResponseEntity<Map> loggedIn = rest.postForEntity(url("/bff/auth/login"),
                json(Map.of("email", email, "password", password)), Map.class);
        assertThat(loggedIn.getStatusCode()).isEqualTo(HttpStatus.OK);

        List<String> cookies = loggedIn.getHeaders().get(HttpHeaders.SET_COOKIE);
        assertThat(cookies).isNotNull();
        HttpHeaders headers = new HttpHeaders();
        headers.add(HttpHeaders.COOKIE, cookies.get(0).split(";", 2)[0]);
        createdUserIds.add(userId(headers));
        return headers;
    }

    private void verifyEmail(HttpHeaders session) {
        User user = users.findById(userId(session)).orElseThrow();
        user.setEmailVerified(true);
        users.save(user);
    }

    private void verifyAccountForTrading(HttpHeaders session) {
        long userId = userId(session);

        User user = users.findById(userId).orElseThrow();
        user.setEmailVerified(true);
        users.save(user);

        kyc.approve(userId, KycLevel.BASIC, null);

        String secret = mfa.startTotpEnrolment(userId, "it@example.com", "Exchange").secret();
        String code = Totp.codeAt(secret, Instant.now());
        mfa.confirmTotpEnrolment(userId, code, "127.0.0.1");
    }

    private long userId(HttpHeaders session) {
        return ((Number) dataMap(get(session, "/bff/auth/me")).get("id")).longValue();
    }

    private void fundQuoteBalance(HttpHeaders session) {
        long userId = userId(session);
        balances.credit(userId, symbol.getQuoteAssetId(), FUNDING, ReferenceType.TRANSFER,
                "order-it", "order-it-funding:" + userId + ":" + symbol.getQuoteAssetId());
    }

    private ResponseEntity<Map> placeRaw(HttpHeaders session) {
        return rest.postForEntity(url("/bff/orders"),
                new HttpEntity<>(Map.of("symbol", symbolCode,
                        "side", "BUY",
                        "orderType", "LIMIT",
                        "timeInForce", "GTC",
                        "price", PRICE_DECIMAL,
                        "quantity", QUANTITY_DECIMAL), jsonHeaders(session)),
                Map.class);
    }

    private String place(HttpHeaders session, HttpStatus expected) {
        ResponseEntity<Map> response = rest.postForEntity(url("/bff/orders"),
                new HttpEntity<>(Map.of("symbol", symbolCode,
                        "side", "BUY",
                        "orderType", "LIMIT",
                        "timeInForce", "GTC",
                        "price", PRICE_DECIMAL,
                        "quantity", QUANTITY_DECIMAL), jsonHeaders(session)),
                Map.class);
        assertThat(response.getStatusCode()).isEqualTo(expected);
        return (String) ((Map<?, ?>) response.getBody().get("data")).get("orderId");
    }

    private ResponseEntity<Map> get(HttpHeaders session, String path) {
        return exchange(session, HttpMethod.GET, path, Map.class);
    }

    private <T> ResponseEntity<T> exchange(HttpHeaders session, HttpMethod method, String path,
                                           Class<T> type) {
        return rest.exchange(url(path), method, new HttpEntity<>(jsonHeaders(session)), type);
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> dataMap(ResponseEntity<Map> response) {
        return (Map<String, Object>) body(response);
    }

    @SuppressWarnings("unchecked")
    private List<Map<String, Object>> dataList(ResponseEntity<Map> response) {
        return (List<Map<String, Object>>) body(response);
    }

    private Object body(ResponseEntity<Map> response) {
        assertThat(response.getStatusCode().is2xxSuccessful())
                .as("expected 2xx but got %s: %s", response.getStatusCode(), response.getBody())
                .isTrue();
        return response.getBody().get("data");
    }

    private HttpEntity<Object> json(Object body) {
        return new HttpEntity<>(body, jsonHeaders(null));
    }

    private HttpHeaders jsonHeaders(HttpHeaders session) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        if (session != null) {
            headers.addAll(session);
        }
        return headers;
    }

    private String url(String path) {
        return "http://localhost:" + port + path;
    }

    private KafkaConsumer<String, byte[]> consumer() {
        Properties props = new Properties();
        props.put("bootstrap.servers", "localhost:9092");
        props.put("key.deserializer", StringDeserializer.class.getName());
        props.put("value.deserializer", ByteArrayDeserializer.class.getName());
        props.put("enable.auto.commit", "false");
        return new KafkaConsumer<>(props);
    }

    private List<TopicPartition> commandPartitions() {
        try (KafkaConsumer<String, byte[]> consumer = consumer()) {
            List<TopicPartition> partitions = new ArrayList<>();
            for (PartitionInfo info : consumer.partitionsFor(Topics.SPOT_COMMANDS)) {
                partitions.add(new TopicPartition(info.topic(), info.partition()));
            }
            return partitions;
        }
    }

    private Map<TopicPartition, Long> endOffsets(List<TopicPartition> partitions) {
        try (KafkaConsumer<String, byte[]> consumer = consumer()) {
            consumer.assign(partitions);
            return consumer.endOffsets(partitions);
        }
    }

    private Command awaitCancelCommand(List<TopicPartition> partitions,
                                       Map<TopicPartition, Long> from, String orderId) {
        try (KafkaConsumer<String, byte[]> consumer = consumer()) {
            consumer.assign(partitions);
            from.forEach(consumer::seek);

            Instant deadline = Instant.now().plusSeconds(30);
            while (Instant.now().isBefore(deadline)) {
                ConsumerRecords<String, byte[]> records = consumer.poll(Duration.ofMillis(500));
                for (ConsumerRecord<String, byte[]> record : records) {
                    Command command = parse(record.value());
                    if (command == null || !command.hasCancelOrder()) {
                        continue;
                    }
                    UUID canceled =
                            Ulid.toUuid(command.getCancelOrder().getOrderId().toByteArray());
                    if (canceled.toString().equals(orderId)) {
                        assertThat(record.partition()).as("the market's configured partition")
                                .isEqualTo(symbol.getCommandPartition());
                        return command;
                    }
                }
            }
        }
        throw new AssertionError("no CancelOrder command for " + orderId
                + " reached " + Topics.SPOT_COMMANDS);
    }

    private List<Command.PayloadCase> commandsAbout(List<TopicPartition> partitions,
                                                    Map<TopicPartition, Long> from, String orderId) {
        List<Command.PayloadCase> seen = new ArrayList<>();
        try (KafkaConsumer<String, byte[]> consumer = consumer()) {
            consumer.assign(partitions);
            from.forEach(consumer::seek);
            Instant deadline = Instant.now().plusSeconds(30);
            while (Instant.now().isBefore(deadline)) {
                for (ConsumerRecord<String, byte[]> record : consumer.poll(Duration.ofMillis(200))) {
                    Command command = parse(record.value());
                    if (command == null) {
                        continue;
                    }
                    com.google.protobuf.ByteString about = switch (command.getPayloadCase()) {
                        case PLACE_ORDER -> command.getPlaceOrder().getOrderId();
                        case CANCEL_ORDER -> command.getCancelOrder().getOrderId();
                        default -> null;
                    };
                    if (about != null && Ulid.toUuid(about.toByteArray()).toString().equals(orderId)) {
                        seen.add(command.getPayloadCase());
                        if (command.getPayloadCase() == Command.PayloadCase.CANCEL_ORDER) {
                            return seen;
                        }
                    }
                }
            }
        }
        return seen;
    }

    private Command awaitCancelAllCommand(List<TopicPartition> partitions,
                                          Map<TopicPartition, Long> from, long userId) {
        try (KafkaConsumer<String, byte[]> consumer = consumer()) {
            consumer.assign(partitions);
            from.forEach(consumer::seek);

            Instant deadline = Instant.now().plusSeconds(30);
            while (Instant.now().isBefore(deadline)) {
                for (ConsumerRecord<String, byte[]> record : consumer.poll(Duration.ofMillis(500))) {
                    Command command = parse(record.value());
                    if (command != null && command.hasCancelAllOrders()
                            && command.getCancelAllOrders().getUserId() == userId) {
                        return command;
                    }
                }
            }
        }
        throw new AssertionError("no CancelAllOrders for user " + userId
                + " reached " + Topics.SPOT_COMMANDS);
    }

    private static Command parse(byte[] value) {
        try {
            return Command.parseFrom(value);
        } catch (Exception e) {
            return null;
        }
    }
}
