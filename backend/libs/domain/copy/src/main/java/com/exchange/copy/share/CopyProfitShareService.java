package com.exchange.copy.share;

import com.exchange.common.id.Ulid;
import com.exchange.common.money.Money;
import com.exchange.copy.settings.CopyQuoteAsset;
import com.exchange.copy.follow.CopyFollow;
import com.exchange.copy.follow.CopyFollowRepository;
import com.exchange.copy.leader.CopyLeaderRepository;
import com.exchange.copy.order.CopyOrderRepository;
import com.exchange.copy.position.CopyPosition;
import com.exchange.copy.position.CopyPositionRepository;
import com.exchange.spot.symbol.SpotSymbol;
import com.exchange.spot.symbol.SpotSymbolRepository;
import com.exchange.spot.trade.SpotTrade;
import com.exchange.spot.trade.SpotTradeRepository;
import com.exchange.wallet.balance.Balance;
import com.exchange.wallet.balance.BalanceRepository;
import com.exchange.wallet.balance.BalanceService;
import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * {@code due = max(realized x rate - already paid, 0)} at the follow's frozen rate: a loss after a payout is made up
 * before more is due. A short copy account pays what it has and owes the rest: nothing is sold to pay.
 */
@Service
public class CopyProfitShareService {

    private final CopyFollowRepository follows;
    private final CopyLeaderRepository leaders;
    private final CopyOrderRepository copyOrders;
    private final CopyPositionRepository positions;
    private final CopyProfitShareRepository shares;
    private final SpotSymbolRepository markets;
    private final SpotTradeRepository trades;
    private final BalanceRepository balances;
    private final BalanceService balanceService;
    private final CopyQuoteAsset quoteAsset;

    public CopyProfitShareService(CopyFollowRepository follows, CopyLeaderRepository leaders,
                                  CopyOrderRepository copyOrders, CopyPositionRepository positions,
                                  CopyProfitShareRepository shares, SpotSymbolRepository markets,
                                  SpotTradeRepository trades, BalanceRepository balances,
                                  BalanceService balanceService, CopyQuoteAsset quoteAsset) {
        this.follows = follows;
        this.leaders = leaders;
        this.copyOrders = copyOrders;
        this.positions = positions;
        this.shares = shares;
        this.markets = markets;
        this.trades = trades;
        this.balances = balances;
        this.balanceService = balanceService;
        this.quoteAsset = quoteAsset;
    }

    /** Joins the caller's transaction. {@code week} is a WEEKLY settlement's idempotency key, null otherwise. */
    @Transactional
    public Optional<CopyProfitShare> settle(UUID followId, ShareTrigger trigger, LocalDate week) {
        if (trigger == ShareTrigger.WEEKLY && shares.existsByFollowIdAndWeek(followId, week)) {
            return Optional.empty();
        }
        CopyFollow follow = follows.findById(followId).orElseThrow();
        follow.setRealizedProfit(follow.getRealizedProfit() + realizeSinceLast(follow));
        long due = Math.max(Money.applyBps(follow.getRealizedProfit(), follow.getProfitShareBps())
                - follow.getSharedProfit(), 0);
        if (due == 0) {
            follows.save(follow);
            return Optional.empty();
        }
        long available = balances.findByUserIdAndAssetId(follow.getCopyUserId(), quoteAsset.id())
                .map(Balance::getAvailable).orElse(0L);
        long paid = Math.min(due, available);
        CopyProfitShare share = new CopyProfitShare(Ulid.randomUuid(), followId, trigger, week,
                follow.getProfitShareBps(), follow.getRealizedProfit(), due, paid);
        if (paid > 0) {
            Long leaderAccount = leaders.findById(follow.getLeaderId()).orElseThrow().getUserId();
            balanceService.payProfitShare(follow.getCopyUserId(), quoteAsset.id(), paid, share.getId().toString(),
                    "copy-share:" + share.getId() + ":out");
            balanceService.receiveProfitShare(leaderAccount, quoteAsset.id(), paid, share.getId().toString(),
                    "copy-share:" + share.getId() + ":in");
            follow.setSharedProfit(follow.getSharedProfit() + paid);
        }
        follows.save(follow);
        return Optional.of(shares.save(share));
    }

    private long realizeSinceLast(CopyFollow follow) {
        long realized = 0;
        for (Long symbolId : copyOrders.marketsOf(follow.getId())) {
            SpotSymbol market = markets.findById(symbolId).orElseThrow();
            CopyPosition position = positions.findByFollowIdAndAssetId(follow.getId(), market.getBaseAssetId())
                    .orElseGet(() -> new CopyPosition(follow.getId(), market.getBaseAssetId()));
            for (SpotTrade trade : trades.ofAccountAfter(follow.getCopyUserId(), symbolId, position.getLastSequence())) {
                realized += PositionMath.apply(position, trade, follow.getCopyUserId(), market.getBaseAssetId(),
                        market.getQuoteAssetId());
            }
            positions.save(position);
        }
        return realized;
    }
}
