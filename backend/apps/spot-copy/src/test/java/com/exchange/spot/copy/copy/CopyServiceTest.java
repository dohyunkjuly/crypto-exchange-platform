package com.exchange.spot.copy.copy;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.eq;

import com.exchange.common.id.Ulid;
import com.exchange.copy.follow.CopyCloseService;
import com.exchange.copy.settings.CopyQuoteAsset;
import com.exchange.copy.follow.CloseReason;
import com.exchange.copy.follow.CopyFollow;
import com.exchange.copy.follow.CopyFollowRepository;
import com.exchange.copy.follow.CopyMode;
import com.exchange.copy.follow.FollowStatus;
import com.exchange.copy.leadorder.CopyLeadOrder;
import com.exchange.copy.order.CopyOrder;
import com.exchange.copy.order.CopyOrderReason;
import com.exchange.copy.order.CopyOrderRepository;
import com.exchange.copy.order.CopyOrderStatus;
import com.exchange.copy.settings.CopySettings;
import com.exchange.copy.settings.CopySettingsRepository;
import com.exchange.fee.FeeProduct;
import com.exchange.fee.FeeQueryService;
import com.exchange.fee.FeeRates;
import com.exchange.spot.order.OrderService;
import com.exchange.spot.order.OrderService.CopiesPlaced;
import com.exchange.spot.order.OrderService.CopyRequest;
import com.exchange.spot.order.OrderType;
import com.exchange.spot.order.Side;
import com.exchange.spot.order.SpotOrder;
import com.exchange.spot.order.TimeInForce;
import com.exchange.spot.order.dto.OrderDetail;
import com.exchange.spot.order.exception.OrderExceptions.EngineUnavailableException;
import com.exchange.spot.order.exception.OrderExceptions.SymbolNotTradingException;
import com.exchange.spot.symbol.SpotSymbol;
import com.exchange.spot.symbol.SpotSymbolRepository;
import com.exchange.user.eligibility.EligibilityService;
import com.exchange.wallet.asset.Asset;
import com.exchange.wallet.asset.AssetService;
import com.exchange.wallet.balance.Balance;
import com.exchange.wallet.balance.BalanceRepository;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;
import org.springframework.dao.DataIntegrityViolationException;

class CopyServiceTest {

    private static final long ONE = 100_000_000L;
    private static final long FOLLOWER = 1L;
    private static final long ACCOUNT = 2L;
    private static final long USDT = 3L;
    private static final long BTC = 4L;
    private static final FeeRates FEES = new FeeRates(2, 5);

    private final CopyFollowRepository follows = Mockito.mock(CopyFollowRepository.class);
    private final CopyOrderRepository copyOrders = Mockito.mock(CopyOrderRepository.class);
    private final CopySettingsRepository settings = Mockito.mock(CopySettingsRepository.class);
    private final SpotSymbolRepository markets = Mockito.mock(SpotSymbolRepository.class);
    private final BalanceRepository balances = Mockito.mock(BalanceRepository.class);
    private final EligibilityService eligibility = Mockito.mock(EligibilityService.class);
    private final FeeQueryService feeQuery = Mockito.mock(FeeQueryService.class);
    private final OrderService orderService = Mockito.mock(OrderService.class);
    private final CopyCloseService closes = Mockito.mock(CopyCloseService.class);
    private final AssetService assets = Mockito.mock(AssetService.class);
    private final CopyService service = new CopyService(follows, copyOrders, settings, markets, balances,
            eligibility, feeQuery, orderService, closes, new CopyQuoteAsset(assets, "USDT"));

    private final UUID leaderId = Ulid.randomUuid();
    private final CopyFollow follow = new CopyFollow(Ulid.randomUuid(), leaderId, FOLLOWER, ACCOUNT,
            CopyMode.FIXED_RATIO, null, 1000);
    private final SpotSymbol market = Mockito.spy(new SpotSymbol("BTCUSDT", BTC, USDT, 1_000_000L, 100_000L,
            100_000L, 1_000 * ONE, 10 * ONE, 0));
    private final CopyLeadOrder lead = new CopyLeadOrder(Ulid.randomUuid(), leaderId, 10L, Side.BUY,
            CopyLeadOrder.WHOLE / 2, 500 * ONE, 5 * ONE);
    private final List<Balance> held = new ArrayList<>();

    @BeforeEach
    void setUp() {
        lead.addFill(1, 5 * ONE, 500 * ONE);
        Mockito.doReturn(10L).when(market).getId();
        Mockito.when(markets.findById(10L)).thenReturn(Optional.of(market));
        Asset usdt = Mockito.mock(Asset.class);
        Mockito.when(usdt.getId()).thenReturn(USDT);
        Mockito.when(assets.getBySymbol("USDT")).thenReturn(usdt);
        CopySettings row = Mockito.mock(CopySettings.class);
        Mockito.when(row.getFailureLimit()).thenReturn(5);
        Mockito.when(settings.findById(CopySettings.SINGLETON_ID)).thenReturn(Optional.of(row));
        Mockito.when(follows.findByLeaderIdAndStatus(leaderId, FollowStatus.ACTIVE)).thenReturn(List.of(follow));
        Mockito.when(follows.findById(follow.getId())).thenReturn(Optional.of(follow));
        Mockito.when(follows.countFailure(follow.getId())).thenReturn(1);
        everyoneMayTrade();
        Mockito.when(feeQuery.ratesFor(anyCollection(), eq(FeeProduct.SPOT))).thenAnswer(call -> call.<Set<Long>>getArgument(0)
                .stream().collect(Collectors.toMap(payer -> payer, payer -> FEES)));
        Mockito.when(balances.findByUserIdIn(any())).thenAnswer(call -> List.copyOf(held));
        holds(ACCOUNT, USDT, 1_000 * ONE);
    }

    @Test
    @DisplayName("many followers: each gets one copy, in batches no bigger than the limit, "
            + "and nobody is always in the first batch")
    void manyFollowersInBatchesAndShuffled() {
        int count = CopyService.BATCH * 2 + 40;
        List<CopyFollow> many = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            long account = 100 + i;
            many.add(new CopyFollow(Ulid.randomUuid(), leaderId, 1_000L + i, account, CopyMode.FIXED_RATIO, null, 1000));
            holds(account, USDT, 1_000 * ONE);
        }
        Mockito.when(follows.findByLeaderIdAndStatus(leaderId, FollowStatus.ACTIVE)).thenReturn(many);
        List<List<Long>> batches = new ArrayList<>();
        placing(batches);

        boolean everOutOfFirstBatch = false;
        for (int run = 0; run < 10; run++) {
            batches.clear();
            service.copy(lead);
            assertThat(batches).extracting(List::size).containsExactly(CopyService.BATCH, CopyService.BATCH, 40);
            assertThat(batches.stream().flatMap(List::stream)).hasSize(count).doesNotHaveDuplicates();
            if (!batches.get(0).contains(100L)) {
                everOutOfFirstBatch = true;
            }
        }
        assertThat(everOutOfFirstBatch).isTrue();
        Mockito.verify(balances, Mockito.times(10)).findByUserIdIn(any());
        Mockito.verify(eligibility, Mockito.times(10)).whoCanTrade(any());
        Mockito.verify(feeQuery, Mockito.times(10)).ratesFor(anyCollection(), eq(FeeProduct.SPOT));
        Mockito.verifyNoMoreInteractions(balances, eligibility, feeQuery);
    }

    @Test
    @DisplayName("a batch that breaks goes up to be tried again, and nobody in it is recorded as failed")
    void aBrokenBatchIsTriedAgain() {
        Mockito.when(orderService.placeCopyOrders(any(), any(), any()))
                .thenThrow(new IllegalStateException("database is down"));

        assertThatThrownBy(() -> service.copy(lead)).isInstanceOf(IllegalStateException.class);

        Mockito.verify(copyOrders, Mockito.never()).saveAll(any());
        Mockito.verify(follows, Mockito.never()).countFailure(any());
    }

    @Test
    @DisplayName("losing the race to record a copy goes up to be tried again: nothing is counted against the follower")
    void theSecondOfTwoIsNotAFailure() {
        Mockito.when(orderService.placeCopyOrders(any(), any(), any()))
                .thenThrow(new DataIntegrityViolationException("uq_copy_orders_lead_order_follow"));

        assertThatThrownBy(() -> service.copy(lead)).isInstanceOf(DataIntegrityViolationException.class);

        Mockito.verify(copyOrders, Mockito.never()).saveAll(any());
        Mockito.verify(follows, Mockito.never()).countFailure(any());
    }

    @Test
    @DisplayName("a follower's copy is placed in their copy account at their own fees, with its record written "
            + "in the placing transaction")
    void placesTheCopy() {
        Map<Long, UUID> orderIds = placing(new ArrayList<>());

        service.copy(lead);

        assertThat(requested()).containsExactly(new CopyRequest(ACCOUNT, FEES, Side.BUY, OrderType.LIMIT,
                TimeInForce.IOC, 10_050_000_000L, 497_500_000L));
        CopyOrder copy = saved();
        assertThat(copy.getStatus()).isEqualTo(CopyOrderStatus.PLACED);
        assertThat(copy.getOrderId()).isEqualTo(orderIds.get(ACCOUNT));
        assertThat(copy.getLeadOrderId()).isEqualTo(lead.getOrderId());
        assertThat(copy.getFollowId()).isEqualTo(follow.getId());
        Mockito.verify(follows, Mockito.never()).countFailure(any());
    }

    @Test
    @DisplayName("a buy is capped at the follower's own slippage cap")
    void followersOwnCap() {
        follow.setSlippageCapBps(30);
        placing(new ArrayList<>());

        service.copy(lead);

        assertThat(requested().get(0).price()).isEqualTo(10_030_000_000L);
    }

    @Test
    @DisplayName("a lead order already copied for a follow is not copied again")
    void copiesOnce() {
        Mockito.when(copyOrders.followsCopied(lead.getOrderId())).thenReturn(Set.of(follow.getId()));

        service.copy(lead);

        Mockito.verifyNoInteractions(orderService);
        Mockito.verify(copyOrders, Mockito.never()).saveAll(any());
    }

    @Test
    @DisplayName("a follower who may not trade, or has nothing to spend, has the copy recorded as failed and counted")
    void failuresBeforePlacing() {
        Mockito.doReturn(Set.of()).when(eligibility).whoCanTrade(any());
        service.copy(lead);
        assertThat(saved().getReason()).isEqualTo(CopyOrderReason.NOT_ELIGIBLE);

        Mockito.reset(copyOrders);
        everyoneMayTrade();
        held.clear();
        holds(ACCOUNT, USDT, 0);
        service.copy(lead);
        CopyOrder failed = saved();
        assertThat(failed.getStatus()).isEqualTo(CopyOrderStatus.FAILED);
        assertThat(failed.getReason()).isEqualTo(CopyOrderReason.INSUFFICIENT_BALANCE);
        assertThat(failed.getOrderId()).isNull();

        Mockito.verify(follows, Mockito.times(2)).countFailure(follow.getId());
        Mockito.verifyNoInteractions(orderService);
    }

    @Test
    @DisplayName("a follower whose balance was gone by the time it was locked is a failed copy, counted; "
            + "the others in the batch are placed")
    void shortOfFundsAtTheLock() {
        CopyFollow other = new CopyFollow(Ulid.randomUuid(), leaderId, 7L, 8L, CopyMode.FIXED_RATIO, null, 1000);
        holds(8L, USDT, 1_000 * ONE);
        Mockito.when(follows.findByLeaderIdAndStatus(leaderId, FollowStatus.ACTIVE)).thenReturn(List.of(follow, other));
        Mockito.when(follows.countFailure(other.getId())).thenReturn(0);
        SpotOrder order = Mockito.mock(SpotOrder.class);
        Mockito.when(order.getUserId()).thenReturn(ACCOUNT);
        Mockito.when(order.getId()).thenReturn(Ulid.randomUuid());
        Mockito.when(order.getSide()).thenReturn(Side.BUY);
        Mockito.when(orderService.placeCopyOrders(any(), any(), any())).thenAnswer(call -> {
            List<OrderDetail> placed = List.of(new OrderDetail(order, "BTCUSDT"));
            call.<Consumer<List<OrderDetail>>>getArgument(2).accept(placed);
            return new CopiesPlaced(placed, Set.of(8L), Set.of());
        });

        service.copy(lead);

        assertThat(everySaved()).extracting(CopyOrder::getFollowId, CopyOrder::getStatus, CopyOrder::getReason)
                .containsExactlyInAnyOrder(
                        org.assertj.core.groups.Tuple.tuple(follow.getId(), CopyOrderStatus.PLACED, null),
                        org.assertj.core.groups.Tuple.tuple(other.getId(), CopyOrderStatus.FAILED,
                                CopyOrderReason.INSUFFICIENT_BALANCE));
        Mockito.verify(follows).countFailure(other.getId());
        Mockito.verify(follows, Mockito.never()).countFailure(follow.getId());
    }

    @Test
    @DisplayName("a market with no engine running is a skipped copy, not a failed one")
    void pausedMarketSkips() {
        Mockito.when(orderService.placeCopyOrders(any(), any(), any())).thenThrow(new EngineUnavailableException());
        service.copy(lead);
        assertThat(saved().getStatus()).isEqualTo(CopyOrderStatus.SKIPPED);
        assertThat(saved().getReason()).isEqualTo(CopyOrderReason.MARKET_PAUSED);
        Mockito.verify(follows, Mockito.never()).countFailure(any());
    }

    @Test
    @DisplayName("a market the order path refuses is a failed copy")
    void refused() {
        Mockito.when(orderService.placeCopyOrders(any(), any(), any())).thenThrow(new SymbolNotTradingException());
        service.copy(lead);
        assertThat(saved().getReason()).isEqualTo(CopyOrderReason.MARKET_CLOSED);
        Mockito.verify(follows).countFailure(follow.getId());
    }

    @Test
    @DisplayName("a sell with nothing held is skipped: recorded so it is not looked at again, and not counted")
    void nothingToSellIsSkipped() {
        CopyLeadOrder sell = new CopyLeadOrder(Ulid.randomUuid(), leaderId, 10L, Side.SELL, CopyLeadOrder.WHOLE, ONE, ONE);
        sell.addFill(1, ONE, 100 * ONE);

        service.copy(sell);

        CopyOrder skipped = saved();
        assertThat(skipped.getStatus()).isEqualTo(CopyOrderStatus.SKIPPED);
        assertThat(skipped.getReason()).isEqualTo(CopyOrderReason.NOTHING_TO_SELL);
        Mockito.verify(follows, Mockito.never()).countFailure(any());
        Mockito.verifyNoInteractions(orderService);
    }

    @Test
    @DisplayName("the failure that reaches the limit closes the account; one short of it does not")
    void closesAtTheLimit() {
        Mockito.doReturn(Set.of()).when(eligibility).whoCanTrade(any());
        follow.setFailuresInRow(4);
        service.copy(lead);
        Mockito.verifyNoInteractions(closes);

        Mockito.reset(copyOrders);
        follow.setFailuresInRow(5);
        service.copy(lead);
        Mockito.verify(closes).begin(follow.getId(), CloseReason.FAILURES);
    }

    @Test
    @DisplayName("a copy that traded is filled and the count starts again; the same trade twice changes nothing more")
    void filled() {
        CopyOrder copy = copy(lead.getOrderId());

        service.filled(copy);
        service.filled(copy);

        assertThat(copy.getStatus()).isEqualTo(CopyOrderStatus.FILLED);
        Mockito.verify(follows, Mockito.times(1)).clearFailures(follow.getId());
    }

    @Test
    @DisplayName("a copy that closed unfilled is one failure, however often its cancel is delivered")
    void notFilled() {
        CopyOrder copy = copy(lead.getOrderId());

        service.notFilled(copy, CopyOrderReason.NOT_FILLED);
        service.notFilled(copy, CopyOrderReason.NOT_FILLED);

        assertThat(copy.getStatus()).isEqualTo(CopyOrderStatus.FAILED);
        assertThat(copy.getReason()).isEqualTo(CopyOrderReason.NOT_FILLED);
        Mockito.verify(follows, Mockito.times(1)).countFailure(follow.getId());
    }

    @Test
    @DisplayName("a copy that filled and was then cancelled for its remainder stays filled")
    void aCancelAfterAFillIsNotAFailure() {
        CopyOrder copy = copy(lead.getOrderId());
        service.filled(copy);

        service.notFilled(copy, CopyOrderReason.NOT_FILLED);

        assertThat(copy.getStatus()).isEqualTo(CopyOrderStatus.FILLED);
        Mockito.verify(follows, Mockito.never()).countFailure(any());
    }

    @Test
    @DisplayName("a closing sale that does not fill is recorded, and counts against nobody")
    void aClosingSaleIsNotCounted() {
        CopyOrder sale = copy(null);

        service.notFilled(sale, CopyOrderReason.NOT_FILLED);
        service.filled(copy(null));

        assertThat(sale.getStatus()).isEqualTo(CopyOrderStatus.FAILED);
        Mockito.verify(follows, Mockito.never()).countFailure(any());
        Mockito.verify(follows, Mockito.never()).clearFailures(any());
    }

    private CopyOrder copy(UUID leadOrderId) {
        return new CopyOrder(Ulid.randomUuid(), follow.getId(), leadOrderId, Ulid.randomUuid(), 10L, Side.BUY,
                CopyOrderStatus.PLACED, null);
    }

    private void holds(long account, long assetId, long available) {
        Balance balance = Mockito.mock(Balance.class);
        Mockito.when(balance.getUserId()).thenReturn(account);
        Mockito.when(balance.getAssetId()).thenReturn(assetId);
        Mockito.when(balance.getAvailable()).thenReturn(available);
        held.add(balance);
    }

    private void everyoneMayTrade() {
        Mockito.doAnswer(call -> Set.copyOf(call.<List<Long>>getArgument(0))).when(eligibility).whoCanTrade(any());
    }

    private Map<Long, UUID> placing(List<List<Long>> batches) {
        Map<Long, UUID> orderIds = new HashMap<>();
        Mockito.when(orderService.placeCopyOrders(any(), any(), any())).thenAnswer(call -> {
            List<CopyRequest> requests = call.getArgument(1);
            batches.add(requests.stream().map(CopyRequest::userId).toList());
            List<OrderDetail> placed = new ArrayList<>();
            for (CopyRequest request : requests) {
                SpotOrder order = Mockito.mock(SpotOrder.class);
                UUID orderId = Ulid.randomUuid();
                orderIds.put(request.userId(), orderId);
                Mockito.when(order.getId()).thenReturn(orderId);
                Mockito.when(order.getUserId()).thenReturn(request.userId());
                Mockito.when(order.getSide()).thenReturn(request.side());
                placed.add(new OrderDetail(order, "BTCUSDT"));
            }
            call.<Consumer<List<OrderDetail>>>getArgument(2).accept(placed);
            return new CopiesPlaced(placed, Set.of(), Set.of());
        });
        return orderIds;
    }

    @SuppressWarnings("unchecked")
    private List<CopyRequest> requested() {
        ArgumentCaptor<List<CopyRequest>> requests = ArgumentCaptor.forClass(List.class);
        Mockito.verify(orderService).placeCopyOrders(eq(market), requests.capture(), any());
        return requests.getValue();
    }

    private CopyOrder saved() {
        assertThat(everySaved()).hasSize(1);
        return everySaved().get(0);
    }

    @SuppressWarnings("unchecked")
    private List<CopyOrder> everySaved() {
        ArgumentCaptor<List<CopyOrder>> saved = ArgumentCaptor.forClass(List.class);
        Mockito.verify(copyOrders, Mockito.atLeastOnce()).saveAll(saved.capture());
        return saved.getAllValues().stream().flatMap(List::stream).toList();
    }
}
