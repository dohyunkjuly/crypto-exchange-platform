package com.exchange.wallet.treasury;

import com.exchange.wallet.balance.BalanceRepository;
import com.exchange.wallet.balance.BalanceService;
import com.exchange.wallet.ledger.LedgerEntryRepository;
import com.exchange.wallet.ledger.LedgerEntryType;
import com.exchange.wallet.ledger.ReferenceType;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Reconciles to a total, earned minus its own FEE_SWEEP entries: no watermark, so a crash at any point is safe.
 * Never reads the balance: staff move fees on to the treasury, and that would sweep them again.
 */
@Service
public class FeeSweepService {

    private static final Logger log = LoggerFactory.getLogger(FeeSweepService.class);

    private final BalanceService balances;
    private final BalanceRepository balanceRows;
    private final LedgerEntryRepository ledger;
    private final FeeRollupService rollup;

    public FeeSweepService(BalanceService balances, BalanceRepository balanceRows,
                           LedgerEntryRepository ledger, FeeRollupService rollup) {
        this.balances = balances;
        this.balanceRows = balanceRows;
        this.ledger = ledger;
        this.rollup = rollup;
    }

    public List<Long> assetsWithFees() {
        return ledger.assetIdsWithAnyOf(FeeRollupService.FEE_FLOW);
    }

    @Transactional
    public long sweep(Long feeAccountId, Long assetId, Instant now) {
        // Lock first: two runs must not both read "credited" before either writes. The row may not exist yet.
        balanceRows.findForUpdate(feeAccountId, assetId);
        long credited = ledger.sumForAccount(feeAccountId, assetId, LedgerEntryType.FEE_SWEEP);

        long earned = earned(assetId, now);
        long difference = earned - credited;
        if (difference <= 0) {
            return 0;
        }
        String key = "fee-sweep:" + assetId + ":" + earned;
        balances.sweepFees(feeAccountId, assetId, difference, ReferenceType.TRADE, null, key);
        log.info("swept {} of asset {} into the fee account ({} earned, {} swept before)",
                difference, assetId, earned, credited);
        return difference;
    }

    public record FeeCheck(Long assetId, long swept, long viaSummaries, long fromLedger) {

        public boolean summariesAgree() {
            return viaSummaries == fromLedger;
        }

        public boolean withinWhatWasEarned() {
            return swept <= fromLedger;
        }

        public boolean ok() {
            return summariesAgree() && withinWhatWasEarned();
        }
    }

    public List<FeeCheck> verify(Long feeAccountId, Instant now) {
        List<FeeCheck> checks = new ArrayList<>();
        for (Long assetId : assetsWithFees()) {
            long swept = ledger.sumForAccount(feeAccountId, assetId, LedgerEntryType.FEE_SWEEP);
            checks.add(new FeeCheck(assetId, swept, earned(assetId, now), earnedFromLedger(assetId, now)));
        }
        return checks;
    }

    public long earnedFromLedger(Long assetId, Instant now) {
        return -ledger.sumByAssetBetween(FeeRollupService.FEE_FLOW, assetId, Instant.EPOCH, now);
    }

    /** Summarised hours plus the ledger after them. An hour in both halves is counted twice, every run. */
    public long earned(Long assetId, Instant now) {
        Instant rolledThrough = rollup.rolledThrough();
        long summarised = rollup.earnedBefore(assetId, rolledThrough);
        long live = -ledger.sumByAssetBetween(FeeRollupService.FEE_FLOW, assetId, rolledThrough, now);
        return summarised + live;
    }
}
