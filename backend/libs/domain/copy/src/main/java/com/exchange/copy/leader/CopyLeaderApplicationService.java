package com.exchange.copy.leader;

import com.exchange.copy.settings.CopyQuoteAsset;
import com.exchange.copy.leader.exception.LeaderExceptions.LeadAmountOutOfRangeException;
import com.exchange.copy.leader.CopyLeader;
import com.exchange.copy.settings.CopySettings;
import com.exchange.copy.settings.CopySettingsRepository;
import com.exchange.user.eligibility.EligibilityService;
import com.exchange.wallet.transfer.TransferService;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class CopyLeaderApplicationService {

    private final CopyLeaderService leaders;
    private final CopySettingsRepository settings;
    private final EligibilityService eligibility;
    private final TransferService transfers;
    private final CopyQuoteAsset quoteAsset;

    public CopyLeaderApplicationService(CopyLeaderService leaders, CopySettingsRepository settings,
                                        EligibilityService eligibility, TransferService transfers,
                                        CopyQuoteAsset quoteAsset) {
        this.leaders = leaders;
        this.settings = settings;
        this.eligibility = eligibility;
        this.transfers = transfers;
        this.quoteAsset = quoteAsset;
    }

    @Transactional
    public CopyLeader apply(Long userId, String displayName, String bio, boolean showPortfolio, UUID transferId,
                            long amount, String ipAddress) {
        eligibility.requireCanCreateApiKey(userId);
        CopySettings set = settings.findById(CopySettings.SINGLETON_ID).orElseThrow();
        if (amount < set.getLeadMinBalance() || amount > set.getLeadMaxBalance()) {
            throw new LeadAmountOutOfRangeException("a lead account starts with between the minimum and the maximum");
        }
        CopyLeader leader = leaders.apply(userId, displayName, bio, ipAddress);
        leader.setShowPortfolio(showPortfolio);
        transfers.transfer(transferId, userId, leader.getLeadUserId(), quoteAsset.id(), amount, userId);
        return leader;
    }
}
