package com.exchange.copy.leader;

import com.exchange.copy.settings.CopyQuoteAsset;
import com.exchange.copy.leader.exception.LeaderExceptions.LeadBalanceBelowMinimumException;
import com.exchange.copy.leader.exception.LeaderExceptions.NotALeaderException;
import com.exchange.copy.leader.CopyLeader;
import com.exchange.copy.leader.CopyLeaderRepository;
import com.exchange.copy.leader.LeaderStatus;
import com.exchange.copy.settings.CopySettings;
import com.exchange.copy.settings.CopySettingsRepository;
import com.exchange.wallet.balance.Balance;
import com.exchange.wallet.balance.BalanceRepository;
import com.exchange.wallet.transfer.TransferService;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** While leading only the quote asset comes out: a coin withdrawn unsold has no order to copy, so every follower would oversell next time. */
@Service
public class CopyLeadAccountService {

    private final CopyLeaderRepository leaders;
    private final CopySettingsRepository settings;
    private final BalanceRepository balances;
    private final TransferService transfers;
    private final CopyQuoteAsset quoteAsset;

    public CopyLeadAccountService(CopyLeaderRepository leaders, CopySettingsRepository settings,
                                  BalanceRepository balances, TransferService transfers, CopyQuoteAsset quoteAsset) {
        this.leaders = leaders;
        this.settings = settings;
        this.balances = balances;
        this.transfers = transfers;
        this.quoteAsset = quoteAsset;
    }

    @Transactional(readOnly = true)
    public Long accountId(Long userId) {
        return account(userId).getLeadUserId();
    }

    @Transactional(readOnly = true)
    public List<Balance> balances(Long userId) {
        return balances.findByUserId(account(userId).getLeadUserId());
    }

    @Transactional
    public void fund(Long userId, UUID transferId, long amount) {
        transfers.transfer(transferId, userId, account(userId).getLeadUserId(), quoteAsset.id(), amount, userId);
    }

    @Transactional
    public void withdraw(Long userId, UUID transferId, Long assetId, long amount) {
        CopyLeader leader = account(userId);
        if (leader.getStatus() == LeaderStatus.ACTIVE) {
            long available = balances.findByUserIdAndAssetId(leader.getLeadUserId(), quoteAsset.id())
                    .map(Balance::getAvailable).orElse(0L);
            CopySettings set = settings.findById(CopySettings.SINGLETON_ID).orElseThrow();
            if (!assetId.equals(quoteAsset.id()) || available - amount < set.getLeadMinBalance()) {
                throw new LeadBalanceBelowMinimumException("a lead account keeps its minimum while it leads");
            }
        }
        transfers.transfer(transferId, leader.getLeadUserId(), userId, assetId, amount, userId);
    }

    private CopyLeader account(Long userId) {
        return leaders.findByUserId(userId).filter(l -> l.getLeadUserId() != null)
                .orElseThrow(() -> new NotALeaderException("this account has no lead account"));
    }
}
