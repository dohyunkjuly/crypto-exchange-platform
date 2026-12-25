package com.exchange.spot.copy.copy;

import com.exchange.common.id.Ulid;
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
import com.exchange.fee.FeeProduct;
import com.exchange.fee.FeeQueryService;
import com.exchange.fee.FeeRates;
import com.exchange.spot.copy.copy.CopySizing.Fail;
import com.exchange.spot.copy.copy.CopySizing.Place;
import com.exchange.spot.copy.copy.CopySizing.Plan;
import com.exchange.spot.copy.copy.CopySizing.Skip;
import com.exchange.spot.order.OrderService;
import com.exchange.spot.order.OrderService.CopiesPlaced;
import com.exchange.spot.order.OrderService.CopyRequest;
import com.exchange.spot.symbol.SpotSymbol;
import com.exchange.spot.symbol.SpotSymbolRepository;
import com.exchange.user.eligibility.EligibilityService;
import com.exchange.wallet.balance.Balance;
import com.exchange.wallet.balance.BalanceRepository;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/** Once per follower: the copy's row is written with its order and the table refuses a second. Not retried. */
@Service
public class CopyService {

    private static final Logger log = LoggerFactory.getLogger(CopyService.class);

    static final int BATCH = 100;

    private final CopyFollowRepository follows;
    private final CopyOrderRepository copyOrders;
    private final CopySettingsRepository settings;
    private final SpotSymbolRepository markets;
    private final BalanceRepository balances;
    private final EligibilityService eligibility;
    private final FeeQueryService feeQuery;
    private final OrderService orderService;
    private final CopyCloseService closes;
    private final CopyQuoteAsset quoteAsset;

    public CopyService(CopyFollowRepository follows, CopyOrderRepository copyOrders, CopySettingsRepository settings,
                       SpotSymbolRepository markets, BalanceRepository balances,
                       EligibilityService eligibility, FeeQueryService feeQuery, OrderService orderService,
                       CopyCloseService closes, CopyQuoteAsset quoteAsset) {
        this.follows = follows;
        this.copyOrders = copyOrders;
        this.settings = settings;
        this.markets = markets;
        this.balances = balances;
        this.eligibility = eligibility;
        this.feeQuery = feeQuery;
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
        Map<Long, FeeRates> fees = feeQuery.ratesFor(
                followers.stream().map(CopyFollow::getUserId).collect(Collectors.toSet()), FeeProduct.SPOT);

        Collections.shuffle(followers);
        for (int from = 0; from < followers.size(); from += BATCH) {
            copyBatch(followers.subList(from, Math.min(from + BATCH, followers.size())), lead, market.get(),
                    mayTrade, available, fees);
        }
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

    private void copyBatch(List<CopyFollow> followers, CopyLeadOrder lead, SpotSymbol market, Set<Long> mayTrade,
                           Map<Long, Map<Long, Long>> available, Map<Long, FeeRates> fees) {
        Map<CopyFollow, CopyOrderReason> skipped = new LinkedHashMap<>();
        Map<CopyFollow, CopyOrderReason> failed = new LinkedHashMap<>();
        Map<Long, CopyFollow> placing = new LinkedHashMap<>();
        List<CopyRequest> requests = new ArrayList<>();
        for (CopyFollow follow : followers) {
            Map<Long, Long> held = available.getOrDefault(follow.getCopyUserId(), Map.of());
            Plan plan = mayTrade.contains(follow.getCopyUserId())
                    ? CopySizing.plan(follow, lead, market, held.getOrDefault(quoteAsset.id(), 0L),
                            held.getOrDefault(market.getBaseAssetId(), 0L), follow.getSlippageCapBps())
                    : new Fail(CopyOrderReason.NOT_ELIGIBLE);
            switch (plan) {
                case Skip skip -> skipped.put(follow, skip.reason());
                case Fail fail -> failed.put(follow, fail.reason());
                case Place place -> {
                    placing.put(follow.getCopyUserId(), follow);
                    requests.add(new CopyRequest(follow.getCopyUserId(), fees.get(follow.getUserId()), place.side(),
                            place.type(), place.timeInForce(), place.price(), place.quantity()));
                }
            }
        }
        if (!requests.isEmpty()) {
            place(lead, market, placing, requests, skipped, failed);
        }
        record(lead, market, skipped, CopyOrderStatus.SKIPPED);
        record(lead, market, failed, CopyOrderStatus.FAILED);
        failed.keySet().forEach(follow -> countFailure(follow.getId()));
    }

    private void place(CopyLeadOrder lead, SpotSymbol market, Map<Long, CopyFollow> placing,
                       List<CopyRequest> requests, Map<CopyFollow, CopyOrderReason> skipped,
                       Map<CopyFollow, CopyOrderReason> failed) {
        try {
            CopiesPlaced copies = orderService.placeCopyOrders(market, requests, placed -> copyOrders.saveAll(
                    placed.stream().map(made -> new CopyOrder(Ulid.randomUuid(),
                            placing.get(made.order().getUserId()).getId(), lead.getOrderId(), made.order().getId(),
                            market.getId(), made.order().getSide(), CopyOrderStatus.PLACED, null)).toList()));
            copies.shortOfFunds().forEach(account ->
                    failed.put(placing.get(account), CopyOrderReason.INSUFFICIENT_BALANCE));
            copies.invalid().forEach(account -> failed.put(placing.get(account), CopyOrderReason.REFUSED));
        } catch (RuntimeException e) {
            CopyOrderReason reason = CopyOrderReason.ofRefusal(e).orElseThrow(() -> e);
            Map<CopyFollow, CopyOrderReason> outcome = reason == CopyOrderReason.MARKET_PAUSED ? skipped : failed;
            placing.values().forEach(follow -> outcome.put(follow, reason));
        }
    }

    private void record(CopyLeadOrder lead, SpotSymbol market, Map<CopyFollow, CopyOrderReason> reasons,
                        CopyOrderStatus status) {
        if (reasons.isEmpty()) {
            return;
        }
        List<CopyOrder> rows = new ArrayList<>(reasons.size());
        reasons.forEach((follow, reason) -> rows.add(new CopyOrder(Ulid.randomUuid(), follow.getId(),
                lead.getOrderId(), null, market.getId(), lead.getSide(), status, reason)));
        copyOrders.saveAll(rows);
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
