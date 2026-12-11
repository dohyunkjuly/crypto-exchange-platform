package com.exchange.wallet.treasury;

import com.exchange.wallet.ledger.LedgerEntryRepository;
import com.exchange.wallet.ledger.LedgerEntryType;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * An hour rolls up only after {@link #MARGIN}: a late commit into a summarised hour would be counted nowhere.
 * Hours roll in order, never skipped: the watermark is the newest stored hour, so a gap would read as done.
 */
@Service
public class FeeRollupService {

    /** What customers pay and are paid. Never a house entry type. */
    public static final Set<LedgerEntryType> FEE_FLOW =
            Set.of(LedgerEntryType.FEE, LedgerEntryType.REBATE);

    static final Duration MARGIN = Duration.ofMinutes(10);

    private final LedgerEntryRepository ledger;
    private final FeeHourlyTotalRepository totals;

    public FeeRollupService(LedgerEntryRepository ledger, FeeHourlyTotalRepository totals) {
        this.ledger = ledger;
        this.totals = totals;
    }

    public Instant rolledThrough() {
        return totals.newestPeriodStart().map(h -> h.plus(1, ChronoUnit.HOURS)).orElse(Instant.EPOCH);
    }

    @Transactional
    public int rollUpClosedHours(Instant now) {
        Instant closedThrough = now.minus(MARGIN).truncatedTo(ChronoUnit.HOURS);
        Optional<Instant> start = totals.newestPeriodStart()
                .map(h -> h.plus(1, ChronoUnit.HOURS))
                .or(() -> ledger.oldestOf(FEE_FLOW).map(o -> o.truncatedTo(ChronoUnit.HOURS)));
        if (start.isEmpty()) {
            return 0;
        }

        Instant hour = start.get();
        int rolled = 0;
        while (hour.isBefore(closedThrough)) {
            rollUp(hour);
            hour = hour.plus(1, ChronoUnit.HOURS);
            rolled++;
        }
        return rolled;
    }

    @Transactional
    public void rollUp(Instant hour) {
        Instant start = hour.truncatedTo(ChronoUnit.HOURS);
        if (totals.existsByPeriodStart(start)) {
            return;
        }
        Instant end = start.plus(1, ChronoUnit.HOURS);
        List<FeeHourlyTotal> rows = new ArrayList<>();
        for (Object[] row : ledger.sumByAssetAndTypeBetween(FEE_FLOW, start, end)) {
            rows.add(new FeeHourlyTotal(start, (Long) row[0], (LedgerEntryType) row[1],
                    ((Number) row[2]).longValue()));
        }
        totals.saveAll(rows);
    }

    public long earnedBefore(Long assetId, Instant end) {
        return -totals.sumBefore(assetId, end);
    }
}
