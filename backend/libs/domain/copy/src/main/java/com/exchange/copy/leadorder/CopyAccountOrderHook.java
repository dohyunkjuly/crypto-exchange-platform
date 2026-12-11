package com.exchange.copy.leadorder;

import com.exchange.copy.settings.CopyQuoteAsset;
import com.exchange.common.money.Money;
import com.exchange.copy.leader.CopyLeader;
import com.exchange.copy.leader.CopyLeaderRepository;
import com.exchange.copy.leader.LeaderStatus;
import com.exchange.copy.leadorder.CopyLeadOrder;
import com.exchange.copy.leadorder.CopyLeadOrderRepository;
import com.exchange.spot.order.Side;
import com.exchange.spot.order.SubAccountOrderHook;
import com.exchange.spot.order.exception.OrderExceptions.ManualOrderNotAllowedException;
import com.exchange.spot.order.exception.OrderExceptions.MarketNotAllowedException;
import com.exchange.spot.symbol.SpotSymbol;
import com.exchange.user.identity.SubPurpose;
import com.exchange.user.identity.UserRepository;
import com.exchange.wallet.balance.Balance;
import com.exchange.wallet.balance.BalanceRepository;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Component;

/** A lead order's fraction is recorded in the placing transaction: once the order closes the balance has moved. */
@Component
public class CopyAccountOrderHook implements SubAccountOrderHook {

    private final UserRepository users;
    private final CopyLeaderRepository leaders;
    private final CopyLeadOrderRepository leadOrders;
    private final BalanceRepository balances;
    private final CopyQuoteAsset quoteAsset;

    public CopyAccountOrderHook(UserRepository users, CopyLeaderRepository leaders,
                                CopyLeadOrderRepository leadOrders, BalanceRepository balances,
                                CopyQuoteAsset quoteAsset) {
        this.users = users;
        this.leaders = leaders;
        this.leadOrders = leadOrders;
        this.balances = balances;
        this.quoteAsset = quoteAsset;
    }

    @Override
    public void beforeLock(UUID orderId, Long userId, SpotSymbol market, Side side, long lockAmount, long quantity) {
        SubPurpose purpose = users.findById(userId).map(u -> u.getSubPurpose()).orElse(SubPurpose.STANDARD);
        if (purpose == SubPurpose.COPY) {
            throw new ManualOrderNotAllowedException("a copy account is traded by copying, not by hand");
        }
        if (purpose != SubPurpose.LEAD) {
            return;
        }
        if (!market.getQuoteAssetId().equals(quoteAsset.id())) {
            throw new MarketNotAllowedException("a lead account trades " + quoteAsset.symbol() + " markets only");
        }
        Optional<CopyLeader> leader = leaders.findByLeadUserId(userId)
                .filter(l -> l.getStatus() == LeaderStatus.ACTIVE);
        if (leader.isEmpty()) {
            return;
        }
        long basis = basis(userId, market, side);
        if (basis <= 0) {
            return;
        }
        leadOrders.save(new CopyLeadOrder(orderId, leader.get().getId(), market.getId(), side,
                fraction(lockAmount, basis), lockAmount, quantity));
    }

    private long basis(Long userId, SpotSymbol market, Side side) {
        Long assetId = side == Side.BUY ? market.getQuoteAssetId() : market.getBaseAssetId();
        Optional<Balance> balance = balances.findByUserIdAndAssetId(userId, assetId);
        if (balance.isEmpty()) {
            return 0;
        }
        return side == Side.BUY ? balance.get().getAvailable() : balance.get().getTotal();
    }

    static long fraction(long amount, long basis) {
        return Math.max(1, Math.min(CopyLeadOrder.WHOLE, Money.divide(amount, basis)));
    }
}
