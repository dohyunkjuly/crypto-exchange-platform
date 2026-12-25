package com.exchange.spot.copy.copy;

import com.exchange.common.id.Ulid;
import com.exchange.common.money.Money;
import com.exchange.copy.follow.CopyCloseService;
import com.exchange.copy.settings.CopyQuoteAsset;
import com.exchange.copy.follow.CloseReason;
import com.exchange.copy.follow.CopyFollow;
import com.exchange.copy.follow.CopyFollowRepository;
import com.exchange.copy.follow.FollowStatus;
import com.exchange.copy.leadorder.CopyLeadOrder;
import com.exchange.copy.order.CopyOrder;
import com.exchange.copy.order.CopyOrderReason;
import com.exchange.copy.order.CopyOrderRepository;
import com.exchange.copy.order.CopyOrderStatus;
import com.exchange.copy.settings.CopySettings;
import com.exchange.copy.settings.CopySettingsRepository;
import com.exchange.spot.copy.copy.CopySizing.Fail;
import com.exchange.spot.copy.copy.CopySizing.Place;
import com.exchange.spot.copy.copy.CopySizing.Plan;
import com.exchange.spot.copy.copy.CopySizing.Skip;
import com.exchange.spot.order.OrderService;
import com.exchange.spot.symbol.SpotSymbol;
import com.exchange.spot.symbol.SpotSymbolRepository;
import com.exchange.user.eligibility.EligibilityService;
import com.exchange.wallet.balance.Balance;
import com.exchange.wallet.balance.BalanceRepository;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.Semaphore;
import java.util.function.Consumer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;

/** Once per follower: the copy's row is written with its order and the table refuses a second. Not retried. */
@Service
public class CopyService {

    private static final Logger log = LoggerFactory.getLogger(CopyService.class);

    static final int PARALLELISM = 8;

    private final CopyFollowRepository follows;
    private final CopyOrderRepository copyOrders;
    private final CopySettingsRepository settings;
    private final SpotSymbolRepository markets;
    private final BalanceRepository balances;
    private final EligibilityService eligibility;
    private final OrderService orderService;
    private final CopyCloseService closes;
    private final CopyQuoteAsset quoteAsset;

    public CopyService(CopyFollowRepository follows, CopyOrderRepository copyOrders, CopySettingsRepository settings,
                       SpotSymbolRepository markets, BalanceRepository balances,
                       EligibilityService eligibility, OrderService orderService,
                       CopyCloseService closes, CopyQuoteAsset quoteAsset) {
        this.follows = follows;
        this.copyOrders = copyOrders;
        this.settings = settings;
        this.markets = markets;
        this.balances = balances;
        this.eligibility = eligibility;
        this.orderService = orderService;
        this.closes = closes;
        this.quoteAsset = quoteAsset;
    }

    public void copy(CopyLeadOrder lead) {
        Optional<SpotSymbol> market = markets.findById(lead.getSymbolId());
        if (market.isEmpty()) {
            log.error("lead order {} is on market {}, which does not exist; nobody copies it",
                    lead.getOrderId(), lead.getSymbolId());
            return;
        }
        List<CopyFollow> followers = followersNotYetCopied(lead);
        if (followers.isEmpty()) {
            return;
        }
        List<Long> accounts = followers.stream().map(CopyFollow::getCopyUserId).toList();
        Set<Long> mayTrade = eligibility.whoCanTrade(accounts);
        Map<Long, Map<Long, Long>> available = availableBalances(accounts);

        Collections.shuffle(followers);
        eightAtATime(followers, follow -> copyFor(follow, lead, market.get(),
                mayTrade.contains(follow.getCopyUserId()),
                available.getOrDefault(follow.getCopyUserId(), Map.of())));
    }

    private List<CopyFollow> followersNotYetCopied(CopyLeadOrder lead) {
        Set<UUID> copied = copyOrders.followsCopied(lead.getOrderId());
        List<CopyFollow> followers = new ArrayList<>(
                follows.findByLeaderIdAndStatus(lead.getLeaderId(), FollowStatus.ACTIVE));
        followers.removeIf(follow -> copied.contains(follow.getId()));
        return followers;
    }

    private Map<Long, Map<Long, Long>> availableBalances(List<Long> accounts) {
        Map<Long, Map<Long, Long>> available = new HashMap<>();
        for (Balance balance : balances.findByUserIdIn(accounts)) {
            available.computeIfAbsent(balance.getUserId(), id -> new HashMap<>())
                    .put(balance.getAssetId(), balance.getAvailable());
        }
        return available;
    }

    private void eightAtATime(List<CopyFollow> followers, Consumer<CopyFollow> copy) {
        Semaphore slots = new Semaphore(PARALLELISM);
        List<Future<?>> copies = new ArrayList<>(followers.size());
        try (ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor()) {
            for (CopyFollow follow : followers) {
                copies.add(executor.submit(() -> {
                    slots.acquireUninterruptibly();
                    try {
                        copy.accept(follow);
                    } finally {
                        slots.release();
                    }
                }));
            }
        }
        rethrowFirstFailure(copies);
    }

    private static void rethrowFirstFailure(List<Future<?>> copies) {
        for (Future<?> copy : copies) {
            try {
                copy.get();
            } catch (ExecutionException e) {
                if (e.getCause() instanceof RuntimeException runtime) {
                    throw runtime;
                }
                throw new IllegalStateException(e.getCause());
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException("interrupted while placing copies", e);
            }
        }
    }

    private void copyFor(CopyFollow follow, CopyLeadOrder lead, SpotSymbol market, boolean mayTrade,
                         Map<Long, Long> available) {
        Plan plan = mayTrade
                ? CopySizing.plan(follow, lead, market, available.getOrDefault(quoteAsset.id(), 0L),
                        available.getOrDefault(market.getBaseAssetId(), 0L), follow.getSlippageCapBps())
                : new Fail(CopyOrderReason.NOT_ELIGIBLE);
        switch (plan) {
            case Skip skip -> skip(follow, lead, market, skip.reason());
            case Fail fail -> fail(follow, lead, market, fail.reason());
            case Place place -> place(follow, lead, market, place);
        }
    }

    private void place(CopyFollow follow, CopyLeadOrder lead, SpotSymbol market, Place order) {
        try {
            orderService.placeCopyOrder(follow.getCopyUserId(), follow.getUserId(), market.getSymbol(), order.side(),
                    order.type(), order.timeInForce(), order.price() == null ? null : Money.toDecimal(order.price()),
                    Money.toDecimal(order.quantity()),
                    made -> copyOrders.save(new CopyOrder(Ulid.randomUuid(), follow.getId(), lead.getOrderId(),
                            made.order().getId(), market.getId(), order.side(), CopyOrderStatus.PLACED, null)));
        } catch (DataIntegrityViolationException e) {
            log.info("lead order {} is already copied for follow {}", lead.getOrderId(), follow.getId());
        } catch (RuntimeException e) {
            CopyOrderReason reason = CopyOrderReason.ofRefusal(e).orElseThrow(() -> e);
            if (reason == CopyOrderReason.MARKET_PAUSED) {
                skip(follow, lead, market, reason);
            } else {
                fail(follow, lead, market, reason);
            }
        }
    }

    private void skip(CopyFollow follow, CopyLeadOrder lead, SpotSymbol market, CopyOrderReason reason) {
        copyOrders.save(new CopyOrder(Ulid.randomUuid(), follow.getId(), lead.getOrderId(), null, market.getId(),
                lead.getSide(), CopyOrderStatus.SKIPPED, reason));
    }

    private void fail(CopyFollow follow, CopyLeadOrder lead, SpotSymbol market, CopyOrderReason reason) {
        copyOrders.save(new CopyOrder(Ulid.randomUuid(), follow.getId(), lead.getOrderId(), null, market.getId(),
                lead.getSide(), CopyOrderStatus.FAILED, reason));
        countFailure(follow.getId());
    }

    public void filled(CopyOrder copy) {
        if (copy.getStatus() != CopyOrderStatus.PLACED) {
            return;
        }
        copy.setStatus(CopyOrderStatus.FILLED);
        copyOrders.save(copy);
        if (copy.getLeadOrderId() != null) {
            follows.clearFailures(copy.getFollowId());
        }
    }

    public void notFilled(CopyOrder copy, CopyOrderReason reason) {
        if (copy.getStatus() != CopyOrderStatus.PLACED) {
            return;
        }
        copy.setStatus(CopyOrderStatus.FAILED);
        copy.setReason(reason);
        copyOrders.save(copy);
        if (copy.getLeadOrderId() != null) {
            countFailure(copy.getFollowId());
        }
    }

    private void countFailure(UUID followId) {
        if (follows.countFailure(followId) == 0) {
            return;
        }
        int inRow = follows.findById(followId).map(CopyFollow::getFailuresInRow).orElse(0);
        int limit = settings.findById(CopySettings.SINGLETON_ID).orElseThrow().getFailureLimit();
        if (inRow >= limit && closes.begin(followId, CloseReason.FAILURES)) {
            log.info("follow {} closed after {} failed copies in a row", followId, inRow);
        }
    }
}
